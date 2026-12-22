package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.member.dto.MemberLocalSignupRequest;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockReset;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "spring.mvc.log-resolved-exception=true") // 개발 환경에서도 거절한 값을 로그에 남기지 않는다.
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql(scripts = {"/content/fixtures.sql", "/content/signup-terms.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DirtiesContext
class MemberLocalSignupApiTest {
    private static final String PATH = "/api/members/local";
    private static final String EMAIL = "join.test+one@example.org";
    private static final String MIXED = "  Join.Test+One@Example.ORG ";
    private static final String PASSWORD = " Ab~1234567890 "; // 양쪽 공백을 포함해 15자
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired JsonMapper mapper;
    @Autowired MemberSessions sessions;
    @Autowired MovableClockConfig.MovableClock clock;
    // 서버 시작 때 관리자 로그인용 가짜 해시를 만든 호출은 세지 않는다.
    @MockitoSpyBean(reset = MockReset.BEFORE) PasswordEncoder encoder;
    private final Map<String, Long> terms = new HashMap<>();
    private List<Long> required;

    /** 가입 화면이 받은 시행 중인 판을 쓴다. */
    @BeforeEach
    void loadTerms() throws Exception {
        var result = mvc.perform(get("/api/terms")).andExpect(status().isOk()).andReturn();
        mapper.readTree(result.getResponse().getContentAsByteArray()).get("data")
                .forEach(term -> terms.put(term.get("termsType").asString(), term.get("id").asLong()));
        required = List.of(terms.get("SERVICE"), terms.get("SIGNUP_PRIVACY_CONSENT"));
    }

    /** 이 시험 클래스의 컨테이너에 넣은 가입만 정리한다. */
    @AfterEach
    void cleanup() {
        clock.reset();
        db.update("delete from terms_agreement where member_id is not null");
        db.update("delete from member_social_account");
        db.update("delete from member");
    }

    /** 앞뒤 공백과 구분 문자가 있는 입력을 보낸다. */
    Map<String, Object> form(String email, Object password, List<?> ids) {
        return new HashMap<>(Map.of("name", "  가입예시  ", "phone", "010-1234 5678", "email", email,
                "password", password, "agreedTermIds", ids));
    }

    /** 로그인이나 가입 대기 없이도 부를 수 있는 주소다. */
    MockHttpServletRequestBuilder request(Map<String, Object> form) {
        return post(PATH).contentType("application/json").content(mapper.writeValueAsBytes(form));
    }

    /** 가입 화면처럼 CSRF 쿠키와 머리글을 함께 보낸다. */
    ResultActions signup(Map<String, Object> form) throws Exception {
        return mvc.perform(withCsrf(mvc, request(form)));
    }

    /** 실패한 요청의 회원과 동의가 남지 않아야 한다. */
    void assertEmpty() {
        assertThat(db.queryForObject("select count(*) from member", Long.class)).isZero();
        assertThat(db.queryForObject("select count(*) from terms_agreement", Long.class)).isZero();
    }

    /** 제출을 거절한 칸을 화면에 알려 준다. */
    ResultActions invalid(Map<String, Object> form, String field) throws Exception {
        var result = signup(form).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
        assertEmpty();
        return result;
    }

    @Test
    @DisplayName("공백과 대소문자만 다른 두 요청이 겹치면 회원 한 명과 동의 두 건만 남고 중복 응답과 로그에 개인정보가 없다")
    @ExtendWith(OutputCaptureExtension.class)
    void concurrent(CapturedOutput output) throws Exception {
        var ready = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(() -> join(ready, MIXED));
            var two = pool.submit(() -> join(ready, EMAIL));
            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        long id = db.queryForObject("select id from member", Long.class);
        assertThat(db.queryForObject("select email from member", String.class)).isEqualTo(EMAIL);
        assertThat(db.queryForList("select terms_id from terms_agreement where member_id=?", Long.class, id))
                .containsExactlyInAnyOrderElementsOf(required);
        assertThat(db.queryForObject("select count(*) from member_social_account", Long.class)).isZero();
        String hash = db.queryForObject("select password_hash from member", String.class);
        assertThat(hash.equals(PASSWORD)).isFalse();
        assertThat(new BCryptPasswordEncoder().matches(PASSWORD, hash)).isTrue();
        for (String value : List.of(EMAIL, MIXED.strip(), PASSWORD.strip(), hash, "가입예시", "01012345678")) {
            assertThat(output.getAll().contains(value)).isFalse();
        }
    }

    /** 두 요청을 같이 출발시키고 성공·중복에서 허용한 칸 외에는 없는지 본다. */
    int join(CyclicBarrier ready, String email) throws Exception {
        var request = withCsrf(mvc, request(form(email, PASSWORD, required)));
        ready.await(10, TimeUnit.SECONDS);
        var result = mvc.perform(request);
        int status = result.andReturn().getResponse().getStatus();
        if (status == 200) {
            long id = db.queryForObject("select id from member", Long.class);
            result.andExpect(content().json("""
                    {"success":true,"data":{"id":%d},"error":null}
                    """.formatted(id), JsonCompareMode.STRICT));
        } else {
            result.andExpect(content().json("""
                    {"success":false,"data":null,"error":{"code":"MEMBER_ALREADY_REGISTERED",
                     "message":"이미 사용 중인 이메일입니다. 다른 이메일을 입력하거나 로그인해 주세요.","fieldErrors":[]}}
                    """, JsonCompareMode.STRICT));
        }
        return status;
    }

    @Test
    @DisplayName("CSRF가 없으면 403이고 가입해도 로그인되지 않으며 소셜 가입 대기는 그대로 남는다")
    void session() throws Exception {
        var session = new MockHttpSession();
        sessions.begin(session, Provider.KAKAO, "example");
        var pending = sessions.form(session);
        String before = session.getId();
        var form = form(EMAIL, PASSWORD, required);
        mvc.perform(request(form).session(session)).andExpect(status().isForbidden());
        assertEmpty();
        doAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return call.callRealMethod();
        }).when(encoder).encode(anyString());
        mvc.perform(withCsrf(mvc, request(form).session(session))).andExpect(status().isOk());
        verify(encoder).encode(anyString());
        assertThat(session.getId()).isEqualTo(before);
        assertThat(sessions.form(session)).isEqualTo(pending);
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        assertThat(db.queryForObject("select name from member", String.class)).isEqualTo("가입예시");
        assertThat(db.queryForObject("select phone from member", String.class)).isEqualTo("01012345678");
    }

    @Test
    @DisplayName("관리자가 가입을 제출해도 관리자 로그인과 세션 번호가 유지된다")
    @Sql("/member/fixtures.sql")
    void keepLogin() throws Exception {
        var session = login(mvc, "test-super");
        String before = session.getId();
        mvc.perform(withCsrf(mvc, request(form(EMAIL, PASSWORD, required)).session(session)))
                .andExpect(status().isOk());
        assertThat(session.getId()).isEqualTo(before);
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("시행 중인 가입 필수 약관이 없으면 400이고 회원도 남지 않는다")
    void missingTerms() throws Exception {
        clock.advance(Duration.ofDays(-40)); // 첫 시험 약관 시행 전
        invalid(form(EMAIL, PASSWORD, required), "agreedTermIds");
    }

    @Test
    @DisplayName("제출 직전에 새 약관이 시행되면 회원과 동의를 모두 되돌린다")
    void changedTerms() throws Exception {
        clock.advance(Duration.ofHours(12)); // 시험 미래 판 시행
        invalid(form(EMAIL, PASSWORD, required), "agreedTermIds");
    }

    @Test
    @DisplayName("예약용 동의가 섞이거나 필수 판을 생략하거나 판 번호를 소수로 보내면 거절한다")
    void wrongTerms() throws Exception {
        invalid(form(EMAIL, PASSWORD, List.of(required.getFirst(), required.getLast(), terms.get("PRIVACY_CONSENT"))),
                "agreedTermIds");
        invalid(form(EMAIL, PASSWORD, List.of(required.getFirst())), "agreedTermIds");
        invalid(form(EMAIL, PASSWORD, List.of(required.getFirst() + 0.5, required.getLast())), "agreedTermIds");
    }

    @Test
    @DisplayName("두 이메일이 같은 휴대폰을 써도 계정을 합치지 않고 선택 동의와 중복 판은 한 번씩만 기록한다")
    void separateAccounts() throws Exception {
        var ids = List.of(required.getFirst(), required.getLast(), required.getLast(), terms.get("MARKETING"));
        signup(form(EMAIL, PASSWORD, ids)).andExpect(status().isOk());
        signup(form("other@example.org", PASSWORD, required)).andExpect(status().isOk());
        assertThat(db.queryForObject("select count(*) from member", Long.class)).isEqualTo(2);
        assertThat(db.queryForList("""
                select terms_id from terms_agreement a join member m on m.id=a.member_id where m.email=?
                """, Long.class, EMAIL)).containsExactlyInAnyOrderElementsOf(new HashSet<>(ids));
    }

    @Test
    @DisplayName("띄어쓰기를 포함해 72자로 가입하면 앞뒤 띄어쓰기도 그대로 저장한다")
    void maximumLength() throws Exception {
        String password = " " + "a".repeat(69) + "~ ";
        signup(form(EMAIL, password, required)).andExpect(status().isOk());
        String hash = db.queryForObject("select password_hash from member", String.class);
        assertThat(new BCryptPasswordEncoder().matches(password, hash)).isTrue();
    }

    @Test
    @DisplayName("14자·73자·되풀이·이메일과 같은 값·숫자형 비밀번호는 해시 계산 전에 password 칸 오류로 거절한다")
    void invalidPassword() throws Exception {
        invalid(form(EMAIL, PASSWORD.substring(1), required), "password")
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value("15자 이상 입력해 주세요."));
        invalid(form(EMAIL, "a".repeat(72) + "b", required), "password")
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value("72자 이하로 입력해 주세요."));
        for (Object value : List.of("abcd".repeat(4), MIXED, 123456789123456L)) {
            invalid(form(EMAIL, value, required), "password");
        }
        verify(encoder, never()).encode(anyString());
    }

    @Test
    @DisplayName("가입 비밀번호에 한글·이모지·NUL이 섞이면 길이보다 먼저 password 칸에 이유를 알린다")
    void unsupportedCharacter() throws Exception {
        for (String value : List.of("한", PASSWORD + "한", PASSWORD + "🌊", "abcdefgh\0abcdefgh", "a".repeat(72) + "한")) {
            invalid(form(EMAIL, value, required), "password")
                    .andExpect(jsonPath("$.error.fieldErrors[0].reason")
                            .value("영문, 숫자, 특수문자, 띄어쓰기만 쓸 수 있습니다. 한글은 쓸 수 없습니다."));
        }
        verify(encoder, never()).encode(anyString());
    }

    /** 한 칸씩 JSON 문자열이 아닌 값으로 바꾼다. */
    static Stream<Arguments> nonStringInputs() {
        return Stream.of("name", "email", "phone", "password").flatMap(field ->
                Stream.of(123456789123456L, true, false, List.of("예시"), Map.of("key", "예시"), null)
                        .map(value -> Arguments.of(field, value)));
    }

    @ParameterizedTest
    @MethodSource("nonStringInputs")
    @DisplayName("문자열 칸에 숫자·참거짓·배열·객체·null을 보내면 해당 칸 오류를 주고 회원과 동의를 저장하지 않는다")
    void nonStringInput(String field, Object value) throws Exception {
        var form = form(EMAIL, PASSWORD, required);
        form.put(field, value);
        invalid(form, field);
        verify(encoder, never()).encode(anyString());
    }

    @Test
    @DisplayName("줄바꿈 없는 공백뿐인 이름은 해시 계산 전에 거절하고 이름 중간의 공백은 유지한다")
    void nameSpaces() throws Exception {
        var form = form(EMAIL, PASSWORD, required);
        for (String space : List.of("\u00A0", "\u2007", "\u202F")) {
            form.put("name", " " + space + " ");
            invalid(form, "name");
        }
        verify(encoder, never()).encode(anyString());

        form.put("name", "\u00A0 이\u2007음 \u202F");
        signup(form).andExpect(status().isOk());
        assertThat(db.queryForObject("select name from member", String.class)).isEqualTo("이\u2007음");
    }

    @Test
    @DisplayName("비밀번호 따옴표가 빠진 JSON도 400으로 거절하고 해석 오류에 입력값을 남기지 않는다")
    @ExtendWith(OutputCaptureExtension.class)
    void brokenJson(CapturedOutput output) throws Exception {
        String marker = "SyntheticUnquotedInput";
        mvc.perform(withCsrf(mvc, post(PATH).contentType("application/json")
                        .content("{\"password\":" + marker + "}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        assertEmpty();
        assertThat(output.getAll().contains(marker)).isFalse();
    }

    @Test
    @DisplayName("이름이나 비밀번호에 짝이 없는 유니코드 문자가 있으면 다른 글자로 바꾸지 않고 거절한다")
    void malformedText() throws Exception {
        for (String field : List.of("name", "password")) {
            var form = form(EMAIL, PASSWORD, required);
            form.put(field, "깨진문자검사1234567890BROKEN");
            String json = mapper.writeValueAsString(form).replace("BROKEN", "\\ud800");
            mvc.perform(withCsrf(mvc, post(PATH).contentType("application/json").content(json)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
            assertEmpty();
        }
    }

    @Test
    @DisplayName("요청을 출력해도 입력값이 보이지 않고 잘못된 이름·휴대폰·이메일이 개발 로그에 남지 않는다")
    @ExtendWith(OutputCaptureExtension.class)
    void fields(CapturedOutput output) throws Exception {
        var form = form(EMAIL, PASSWORD, required);
        assertThat(mapper.convertValue(form, MemberLocalSignupRequest.class).toString())
                .doesNotContain(EMAIL, PASSWORD.strip(), "가입예시", "1234");
        invalid(form("K@example.org", PASSWORD, required), "email");
        form.put("phone", "01112345678");
        invalid(form, "phone");
        form = form(EMAIL, PASSWORD, required);
        form.put("name", "잘못된이름\n예시");
        invalid(form, "name");
        for (String value : List.of("잘못된이름", "01112345678", "K@example.org", EMAIL, PASSWORD.strip())) {
            assertThat(output.getAll().contains(value)).isFalse();
        }
    }
}
