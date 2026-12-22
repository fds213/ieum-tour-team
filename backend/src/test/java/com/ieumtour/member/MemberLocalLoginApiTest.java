package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.member.dto.MemberLoginRequest;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.repository.MemberRepository;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import jakarta.servlet.http.Cookie;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "spring.mvc.log-resolved-exception=true")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, AdminLoginApiTest.CountingEncoderConfig.class})
@Sql("/member/fixtures.sql")
@Sql(scripts = "/member/cleanup.sql", statements = {"delete from member_social_account", "delete from member"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class MemberLocalLoginApiTest {
    static final String EMAIL = "one.test+login@example.org";
    static final String SOCIAL = "social@example.org";
    @Autowired MockMvc mvc;
    @Autowired JsonMapper mapper;
    @Autowired JdbcTemplate db;
    @Autowired DataSource source;
    @Autowired MemberSessions sessions;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired AdminLoginApiTest.CountingPasswordEncoder encoder;
    @MockitoSpyBean MemberRepository members;
    Cookie csrf;

    /** 시험용 관리자와 같은 해시를 써서 실제 해시와 견준 횟수만 따로 센다. */
    @BeforeEach
    void setup() throws Exception {
        clock.reset();
        encoder.reset();
        csrf = csrfCookie(mvc);
        db.update("insert into member (id, name, phone, email, password_hash) values (1, '자체', '01012345678', ?, ?)",
                EMAIL, PASSWORD_HASH);
        db.update("insert into member (id, name, phone) values (2, '소셜', '01012345678')");
        db.update("insert into member_social_account (member_id, provider, provider_user_id) values (2, 'GOOGLE', ?)", SOCIAL);
    }

    /** CSRF 쿠키와 머리글을 함께 보낸다. */
    MockHttpServletRequestBuilder request(String email, String password) {
        return withCsrf(post("/api/auth/login").contentType("application/json")
                .content(mapper.writeValueAsBytes(new MemberLoginRequest(email, password))), csrf);
    }

    /** 실패 이유가 달라도 같은 응답만 준다. */
    void denied(MockHttpServletRequestBuilder request) throws Exception {
        mvc.perform(request).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"))
                .andExpect(jsonPath("$.error.message").value("이메일 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다."));
    }

    /** 틀린 횟수와 잠금이 풀리는 시각을 DB에서 다시 읽는다. */
    void checkLock(int count, Instant until) {
        assertThat(db.queryForObject("select failed_login_count from member where id=1", Integer.class)).isEqualTo(count);
        assertThat(db.queryForObject("select locked_until from member where id=1", Instant.class)).isEqualTo(until);
    }

    @Test
    @DisplayName("같은 계정에 실패 6건이 겹쳐도 실제 대조는 5번이고, 잠금이 늘지 않아 10분 뒤 로그인된다")
    void concurrentFailures() throws Exception {
        var start = new CyclicBarrier(6);
        var results = new ArrayList<Future<Void>>();
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (int i = 0; i < 6; i++) {
                results.add(pool.submit(() -> {
                    var attempt = request(EMAIL, "wrong");
                    start.await(10, TimeUnit.SECONDS);
                    denied(attempt);
                    return null;
                }));
            }
            for (var result : results) {
                result.get(15, TimeUnit.SECONDS);
            }
        }
        assertThat(encoder.realHashMatches.get()).isEqualTo(5);
        assertThat(encoder.allMatches.get()).isEqualTo(6);
        var until = clock.instant().plusSeconds(600);
        checkLock(0, until);
        clock.advance(Duration.ofSeconds(599));
        denied(request(EMAIL, PASSWORD));
        denied(request(EMAIL, "wrong"));
        checkLock(0, until);
        assertThat(encoder.realHashMatches.get()).isEqualTo(5);
        assertThat(encoder.allMatches.get()).isEqualTo(8);
        clock.advance(Duration.ofSeconds(1));
        mvc.perform(request(EMAIL, PASSWORD)).andExpect(status().isOk());
        checkLock(0, null);
        assertThat(db.queryForObject("select last_login_at from member where id=1", Instant.class)).isEqualTo(until);
    }

    @Test
    @DisplayName("4번 틀리고 성공하면 0회가 된다. 이메일 공백과 대소문자는 정리하고 비밀번호 72바이트는 그대로 견준다")
    void successResetsFailures() throws Exception {
        String password = " " + "가".repeat(23) + "a ";
        db.update("update member set password_hash=? where id=1", encoder.encode(password));
        for (int i = 1; i <= 4; i++) {
            denied(request(EMAIL, password.strip()));
            checkLock(i, null);
        }
        mvc.perform(request(" One.Test+Login@EXAMPLE.ORG ", password)).andExpect(status().isOk());
        checkLock(0, null);
        String spaces = " ".repeat(14) + "\u3000";
        db.update("update member set password_hash=? where id=1", encoder.encode(spaces));
        mvc.perform(request(EMAIL, spaces)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("새 비밀번호 규칙에 맞지 않는 한글·33자·72자 비밀번호로 저장된 회원도 그대로 로그인한다")
    void oldPasswords() throws Exception {
        for (String password : List.of("전에 만든 비밀번호 예시 1234", "a".repeat(32) + "b", "a".repeat(71) + "b")) {
            db.update("update member set password_hash=? where id=1", encoder.encode(password));
            mvc.perform(request(EMAIL, password)).andExpect(status().isOk());
        }
    }

    @Test
    @DisplayName("없는 계정·소셜 전용·관리자·잘못된 이메일·불일치·중지·잠김 모두 같은 401이고 한 번만 대조한다")
    void indistinguishable() throws Exception {
        for (var email : List.of("missing@example.org", SOCIAL, "test-super", "bad", EMAIL + "\0")) {
            encoder.reset();
            denied(request(email, PASSWORD));
            assertThat(encoder.allMatches.get()).isOne();
            assertThat(encoder.realHashMatches.get()).isZero();
        }
        encoder.reset();
        denied(request(EMAIL, "wrong"));
        assertThat(encoder.allMatches.get()).isOne();
        assertThat(encoder.realHashMatches.get()).isOne();
        db.update("update member set status='DISABLED' where id=1");
        denied(request(EMAIL, PASSWORD));
        assertThat(encoder.allMatches.get()).isEqualTo(2);
        checkLock(1, null);
        db.update("update member set status='ACTIVE', locked_until=? where id=1", clock.instant().atOffset(ZoneOffset.UTC).plusSeconds(30));
        denied(request(EMAIL, PASSWORD));
        assertThat(encoder.allMatches.get()).isEqualTo(3);
        assertThat(encoder.realHashMatches.get()).isOne();
        checkLock(1, clock.instant().plusSeconds(30));
    }

    @Test
    @DisplayName("NUL·73바이트·깨진 비밀번호는 계정을 찾거나 대조하지 않고 401로 끝나며 횟수도 늘지 않는다")
    void rejectBeforeLookup() throws Exception {
        denied(request(EMAIL, PASSWORD + "\0"));
        denied(request(EMAIL, "가".repeat(24) + "a"));
        denied(request(EMAIL, "").content("{\"email\":\"" + EMAIL + "\",\"password\":\"\\ud800\"}"));
        verify(members, never()).findByEmailForUpdate(anyString());
        assertThat(encoder.allMatches.get()).isZero();
        checkLock(0, null);
    }

    @Test
    @DisplayName("다른 거래가 행을 잡으면 약 3초 뒤 401이고 비밀번호 대조와 실패 기록을 건너뛴다")
    void lockWaitLimit() throws Exception {
        denied(request(EMAIL, "wrong"));
        try (var pool = Executors.newSingleThreadExecutor(); var other = source.getConnection();
                var sql = other.createStatement()) {
            other.setAutoCommit(false);
            try {
                sql.execute("select id from member where id=1 for update");
                long start = System.nanoTime();
                pool.submit(() -> {
                    denied(request(EMAIL, "wrong"));
                    return null;
                }).get(8, TimeUnit.SECONDS);
                assertThat(Duration.ofNanos(System.nanoTime() - start).toMillis()).isBetween(2900L, 5000L);
            } finally {
                other.rollback();
            }
        }
        assertThat(encoder.allMatches.get()).isOne();
        checkLock(1, null);
    }

    @Test
    @DisplayName("실패하면 세션을 유지하고 성공하면 번호와 CSRF 값을 바꾸고 소셜 요청·가입 대기와 이전 권한을 지운다")
    void sessionSwitch() throws Exception {
        var session = login(mvc, "test-super");
        String before = session.getId();
        String key = OAuth2AuthorizationRequest.class.getName();
        session.setAttribute(key, "pending");
        sessions.begin(session, Provider.GOOGLE, "pending");
        denied(request(EMAIL, "wrong").session(session));
        assertThat(session.getId()).isEqualTo(before);
        assertThat(sessions.waiting(session)).isTrue();
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());

        var response = mvc.perform(request(EMAIL, PASSWORD).session(session)).andExpect(status().isOk())
                .andExpect(content().json("{\"success\":true,\"data\":null,\"error\":null}", JsonCompareMode.STRICT))
                .andReturn().getResponse();
        assertThat(session.getId()).isNotEqualTo(before);
        assertThat(latestCsrfCookie(response).getValue()).isNotEqualTo(csrf.getValue());
        assertThat(sessions.waiting(session)).isFalse();
        assertThat(session.getAttribute(key)).isNull();
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk()).andExpect(jsonPath("$.data.name").value("자체"));
        mvc.perform(loginRequest(mvc, "test-super", PASSWORD).session(session)).andExpect(status().isOk());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("새 세션은 계정이 잠겨도 유지되고 로그인 12시간 뒤에는 401이다")
    void expires() throws Exception {
        var session = (MockHttpSession) mvc.perform(request(EMAIL, PASSWORD)).andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
        for (int i = 0; i < 5; i++) {
            denied(request(EMAIL, "wrong").session(session));
        }
        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk());
        clock.advance(Duration.ofHours(12));
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("판 번호가 바뀌면 이전 로그인은 끝나고 새 로그인으로는 내 정보를 읽을 수 있다")
    void sessionVersion() throws Exception {
        var old = (MockHttpSession) mvc.perform(request(EMAIL, PASSWORD)).andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
        db.update("update member set session_version = session_version + 1 where id = 1");
        mvc.perform(get("/api/me").session(old)).andExpect(status().isUnauthorized());
        assertThat(old.isInvalid()).isTrue();
        var fresh = (MockHttpSession) mvc.perform(request(EMAIL, PASSWORD)).andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
        mvc.perform(get("/api/me").session(fresh)).andExpect(status().isOk());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("누락·빈 칸·잘못된 JSON은 400이고 성공과 실패 모두 이메일·비밀번호·해시를 기록하지 않는다")
    void noSecrets(CapturedOutput output) throws Exception {
        for (String json : List.of("{}", "null", "{\"email\":\"" + EMAIL + "\"}", "{\"password\":\"" + PASSWORD + "\"}",
                "{\"email\":\"" + EMAIL + "\",\"password\":" + PASSWORD + "}",
                mapper.writeValueAsString(new MemberLoginRequest(EMAIL, "")),
                mapper.writeValueAsString(new MemberLoginRequest(" ", PASSWORD)))) {
            mvc.perform(withCsrf(post("/api/auth/login").contentType("application/json").content(json), csrf))
                    .andExpect(status().isBadRequest());
        }
        denied(request(EMAIL, "bad-secret"));
        mvc.perform(request(EMAIL, PASSWORD)).andExpect(status().isOk());
        assertThat(output.getAll()).doesNotContain(EMAIL, PASSWORD, "bad-secret", PASSWORD_HASH);
        assertThat(new MemberLoginRequest(EMAIL, PASSWORD).toString()).doesNotContain(EMAIL, PASSWORD);
    }
}
