package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.json.JsonCompareMode.STRICT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.member.dto.MemberPasswordResetRequest;
import com.ieumtour.member.repository.MemberRepository;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.*;
import org.springframework.boot.webmvc.test.autoconfigure.*;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"TEST_PASSWORD_RESET_ENABLED=true", "spring.mvc.log-resolved-exception=true"})
@ActiveProfiles("fake-accounts")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql("/reservation/apply-fixtures.sql")
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"},
        statements = {"delete from member_social_account", "delete from member"}, executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class MemberPasswordResetApiTest {
    static final String RESET = "/api/auth/password-reset";
    static final String NEXT = " New Example 1234! ";
    static final String PHONE = "010-1234 5678";
    static final String WRONG = "01000000000";
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired DataSource source;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired JsonMapper mapper;
    @MockitoSpyBean MemberRepository members;
    @MockitoSpyBean PasswordEncoder encoder;
    Cookie csrf;
    String email;

    /** 한도 기록이 시험 사이에 겹치지 않게 주소를 나눈다. */
    @BeforeEach
    void setup(TestInfo test) throws Exception {
        clock.reset();
        csrf = csrfCookie(mvc);
        email = test.getTestMethod().orElseThrow().getName().toLowerCase(Locale.ROOT) + "@example.org";
        db.update("insert into member(id,name,phone,email,password_hash) values(1,'회원','01012345678',?,?)", email, PASSWORD_HASH);
    }

    /** 로그인과 재설정에 같은 방식으로 CSRF 쿠키와 머리글을 넣는다. */
    MockHttpServletRequestBuilder request(String path, Object body) {
        return withCsrf(post(path).contentType("application/json").content(mapper.writeValueAsBytes(body)), csrf);
    }

    /** 허용된 입력은 계정 유무나 변경 결과를 알려 주지 않는다. */
    void reset(String address, String phone) throws Exception {
        mvc.perform(request(RESET, new MemberPasswordResetRequest(address, phone, NEXT))).andExpect(status().isOk())
                .andExpect(content().json("{\"success\":true,\"data\":null,\"error\":null}", STRICT));
    }

    /** 세션을 새로 발급받을 때마다 실제 로그인을 거친다. */
    MockHttpSession signIn(String address, String password, int status) throws Exception {
        return (MockHttpSession) mvc.perform(request("/api/auth/login", Map.of("email", address, "password", password)))
                .andExpect(status().is(status)).andReturn().getRequest().getSession(false);
    }

    /** 해시·판 번호와 함께 실패 횟수나 잠금 시각도 바뀌지 않아야 한다. */
    Map<String, Object> row() {
        return db.queryForMap("select * from member where id=1");
    }

    @Test
    @DisplayName("띄어쓰기를 포함한 8자와 32자로 재설정한 뒤 그대로 로그인할 수 있다")
    void passwordLengths() throws Exception {
        for (String password : List.of(" ab1234 ", " " + "a".repeat(29) + "~ ")) {
            mvc.perform(request(RESET, new MemberPasswordResetRequest(email, PHONE, password)))
                    .andExpect(status().isOk());
            signIn(email, password, 200);
        }
    }

    /** 재설정에서 거절한 새 비밀번호의 칸과 이유를 확인한다. */
    void invalidPassword(String password, String reason) throws Exception {
        mvc.perform(request(RESET, new MemberPasswordResetRequest(email, PHONE, password)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("newPassword"))
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value(reason));
    }

    @Test
    @DisplayName("재설정할 때 한글·이모지·NUL을 먼저 거절하고 7자와 33자도 newPassword 칸에 이유를 알린다")
    void passwordErrors() throws Exception {
        for (String value : List.of("한", NEXT + "한", NEXT + "🌊", "abcdefgh\0abcdefgh", "a".repeat(32) + "한")) {
            invalidPassword(value, "영문, 숫자, 특수문자만 쓸 수 있습니다. 한글은 쓸 수 없습니다.");
        }
        invalidPassword(" ab123 ", "8자 이상 32자 이하로 입력해 주세요.");
        invalidPassword("a".repeat(32) + "b", "8자 이상 32자 이하로 입력해 주세요.");
        verify(encoder, never()).encode(any());
        verify(members, never()).findByEmailForUpdate(any());
    }

    @Test
    @DisplayName("공백·대소문자만 다른 6건이 겹쳐도 해시는 6번, 회원 조회와 변경은 5번만 하고 10분 뒤 다시 받는다")
    void concurrent() throws Exception {
        var start = new CyclicBarrier(6);
        var attempts = IntStream.range(0, 6).mapToObj(i -> (Callable<Void>) () -> {
            start.await(10, TimeUnit.SECONDS);
            reset(i % 2 == 0 ? email : " " + email.toUpperCase(Locale.ROOT) + " ", PHONE);
            return null;
        }).toList();
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (var result : pool.invokeAll(attempts, 15, TimeUnit.SECONDS)) result.get();
        }
        verify(encoder, times(6)).encode(NEXT);
        verify(members, times(5)).findByEmailForUpdate(email);
        assertThat(row().get("session_version")).isEqualTo(5);
        clock.advance(Duration.ofMinutes(10));
        reset(email, PHONE);
        assertThat(row().get("session_version")).isEqualTo(6);
    }

    @Test
    @DisplayName("로그인 3회 실패와 번호 불일치 2회는 로그인 실패 3회다. 여섯 번째는 번호가 맞아도 바뀌지 않고 로그인은 된다")
    void separateLimits() throws Exception {
        for (int i = 0; i < 3; i++) signIn(email, "wrong", 401);
        var before = row();
        reset(email, WRONG);
        reset(email, WRONG);
        assertThat(row().get("failed_login_count")).isEqualTo(3);
        for (int i = 0; i < 3; i++) reset(email, WRONG);
        reset(email, PHONE);
        verify(members, times(8)).findByEmailForUpdate(email);
        assertThat(row()).isEqualTo(before);
        reset("missing@example.org", PHONE);
        signIn(email, PASSWORD, 200);
    }

    @Test
    @DisplayName("로그인 잠금과 사용 중지는 그대로 두고 같은 휴대폰의 소셜 계정도 건드리지 않는다")
    void unavailable() throws Exception {
        db.update("update member set locked_until=? where id=1", clock.instant().plusSeconds(600).atOffset(ZoneOffset.UTC));
        var locked = row();
        reset(email, PHONE);
        assertThat(row()).isEqualTo(locked);
        db.update("update member set status='DISABLED', locked_until=null where id=1");
        var disabled = row();
        reset(email, PHONE);
        assertThat(row()).isEqualTo(disabled);
        db.update("insert into member(id,name,phone) values(2,'소셜','01012345678')");
        db.update("insert into member_social_account(member_id,provider,provider_user_id) values(2,'GOOGLE','social@example.org')");
        var social = db.queryForMap("select * from member where id=2");
        reset("social@example.org", PHONE);
        assertThat(db.queryForMap("select * from member where id=2")).isEqualTo(social);
    }

    @Test
    @DisplayName("회원 행을 3초 안에 잠그지 못하면 200이고 변경 없이 한도만 한 번 쓴다")
    void busy() throws Exception {
        var before = row();
        try (var other = source.getConnection(); var sql = other.createStatement()) {
            other.setAutoCommit(false);
            sql.execute("select id from member where id=1 for update");
            long start = System.nanoTime();
            reset(email, PHONE);
            assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isBetween(2900L, 5500L);
            other.rollback();
        }
        for (int i = 0; i < 4; i++) reset(email, WRONG);
        reset(email, PHONE);
        assertThat(row()).isEqualTo(before);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("CSRF와 입력 오류는 해시 계산·회원 조회 전에 막고 요청·예외 로그에 비밀번호와 개인정보를 남기지 않는다")
    void invalid(CapturedOutput output) throws Exception {
        var valid = new MemberPasswordResetRequest(email, PHONE, NEXT);
        String json = mapper.writeValueAsString(valid);
        mvc.perform(post(RESET).cookie(csrf).contentType("application/json").content(json))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        for (String body : List.of("", "null", "{}", "{" + NEXT, json.replace(email, "bad"),
                json.replace(PHONE, "010"), json.replace(NEXT, "short"), json.replace(NEXT, email),
                json.replace("\"" + NEXT + "\"", "1234567890123456"))) {
            mvc.perform(request(RESET, valid).content(body)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        }
        verify(encoder, never()).encode(any());
        verify(members, never()).findByEmailForUpdate(any());
        reset(email, PHONE);
        assertThat(valid.toString() + output.getAll())
                .doesNotContain(email, NEXT, PHONE, "01012345678", PASSWORD_HASH, (String) row().get("password_hash"));
    }

    @Test
    @DisplayName("재설정한 기기와 다른 기기의 이전 로그인은 모두 끝나고 같은 번호를 쓰는 다른 회원의 세션·예약은 유지된다")
    void sessions() throws Exception {
        String mine = "/api/me/reservations";
        String other = "other@example.org";
        db.update("insert into member(id,name,phone,email,password_hash) values(2,'다른 회원','01012345678',?,?)", other, PASSWORD_HASH);
        var samePhone = signIn(other, PASSWORD, 200);
        var booking = mapper.readTree("""
                {"departureId":4001,"paymentPlan":"FULL","expectedTotalAmount":500000,"bookerName":"예시",
                 "bookerPhone":"01012345678","bookerEmail":"sample@example.org","agreedTermIds":[4101,4102,4103],
                 "travelers":[{"ageType":"ADULT","name":"예시","birthDate":"1985-03-02","gender":"FEMALE",
                 "phone":"01012345678","email":"sample@example.org"}],"cashReceiptRequested":false}
                """);
        mvc.perform(request("/api/reservations", booking).session(samePhone)).andExpect(status().isOk());
        String number = db.queryForObject("select reservation_no from reservation where member_id=2", String.class);
        var current = signIn(email, PASSWORD, 200);
        var list = signIn(email, PASSWORD, 200);
        var detail = signIn(email, PASSWORD, 200);
        var apply = signIn(email, PASSWORD, 200);
        db.update("update member set failed_login_count=2, locked_until=last_login_at where id=1");
        mvc.perform(request(RESET, new MemberPasswordResetRequest(email, PHONE, NEXT)).session(current))
                .andExpect(status().isOk());
        assertThat(row()).containsEntry("session_version", 1).containsEntry("failed_login_count", 0).containsEntry("locked_until", null);
        mvc.perform(get("/api/me").session(current)).andExpect(status().isUnauthorized());
        mvc.perform(get(mine).session(list)).andExpect(status().isUnauthorized());
        mvc.perform(request("/api/reservations", booking).session(apply)).andExpect(status().isUnauthorized());
        assertThat(db.queryForObject("select count(*) from reservation where member_id is distinct from 2", Integer.class)).isZero();
        mvc.perform(get(mine + "/" + number).session(samePhone)).andExpect(status().isOk());
        signIn(other, PASSWORD, 200);
        signIn(email, PASSWORD, 401);
        var fresh = signIn(email, NEXT, 200);
        mvc.perform(request("/api/reservations", booking).session(fresh)).andExpect(status().isOk());
        String own = mine + "/" + db.queryForObject("select reservation_no from reservation where member_id=1", String.class);
        mvc.perform(get(own).session(detail)).andExpect(status().isUnauthorized());
        assertThat(List.of(current, list, detail, apply)).allMatch(MockHttpSession::isInvalid);
        mvc.perform(get(own).session(fresh)).andExpect(status().isOk());
    }
}
