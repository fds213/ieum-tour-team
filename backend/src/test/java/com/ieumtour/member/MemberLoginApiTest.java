package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.member.service.*;
import com.ieumtour.support.*;
import com.sun.net.httpserver.HttpServer;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.*;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, MemberLoginApiTest.Providers.class})
// 이 클래스 전용 시험 DB에서만 가입용 종류 제약을 풀고 실제 필수 약관 판을 넣는다.
@Sql(scripts = {"/member/fixtures.sql", "/content/fixtures.sql", "/content/signup-terms.sql"},
        executionPhase = Sql.ExecutionPhase.BEFORE_TEST_CLASS)
@DirtiesContext
class MemberLoginApiTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired Providers providers;
    @Autowired JsonMapper mapper;
    @Autowired MovableClockConfig.MovableClock clock;
    private boolean wrongNonce;
    static final String PENDING = "/api/members/signup-pending";
    static final String CALLBACK = "/login/oauth2/code/";

    /** 제공자만 모의 서버로 바꾸고 state, 코드 교환, 사용자 정보 조회는 실제 필터로 확인한다. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {
        /** 인증 요청 주소를 제외한 모든 외부 호출을 로컬 서버로 한정한다. */
        @Bean @Primary
        ClientRegistrationRepository testClients(MemberOAuth settings) {
            var env = new org.springframework.mock.env.MockEnvironment();
            var clients = new ArrayList<ClientRegistration>();
            String url = "http://127.0.0.1:" + server.getAddress().getPort();
            for (String name : List.of("google", "kakao", "naver")) {
                env.setProperty("ieum.social." + name + ".id", "example");
                env.setProperty("ieum.social." + name + ".secret", "example");
                var client = settings.registrations(env).findByRegistrationId(name);
                clients.add(ClientRegistration.withClientRegistration(client)
                        .jwkSetUri(url + "/keys").tokenUri(url + "/" + name + "-token")
                        .userInfoUri(url + "/" + name).build());
            }
            return new InMemoryClientRegistrationRepository(clients);
        }

        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final RSAKey key = new RSAKeyGenerator(2048).keyID("local").generate();
        volatile String googleReply;

        Providers() throws Exception {
            reply("/keys", new JWKSet(key.toPublicJWK()).toString());
            reply("/google-token", "");
            for (String provider : List.of("kakao", "naver")) {
                reply("/" + provider + "-token", "{\"access_token\":\"example\",\"token_type\":\"Bearer\",\"expires_in\":300}");
            }
            reply("/kakao", "{\"id\":12345,\"nickname\":\"private\"}");
            reply("/naver", "{\"resultcode\":\"00\",\"response\":{\"id\":\"12345\"}}");
            server.start();
        }

        /** 시험용 응답은 가짜 번호만 사용한다. */
        void reply(String path, String body) {
            server.createContext(path, exchange -> {
                try (exchange) {
                    byte[] data = (path.equals("/google-token") ? googleReply : body).getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, data.length);
                    exchange.getResponseBody().write(data);
                }
            });
        }

        /** 시험이 연 모의 서버만 닫는다. */
        @jakarta.annotation.PreDestroy
        public void stop() {
            server.stop(0);
        }
    }

    /** 시험 전용 컨테이너에서 이 클래스가 넣은 행을 정리한다. */
    @AfterEach
    void cleanup() {
        clock.reset();
        db.update("delete from terms_agreement where member_id is not null");
        db.update("delete from member_social_account");
        db.update("delete from member");
        db.update("delete from terms where terms_type='SIGNUP_PRIVACY_CONSENT' and version='시험 갱신'");
    }

    /** 로그인 요청의 state를 읽고, 구글은 이번 요청에 맞는 ID 토큰도 만든다. */
    String start(MockHttpSession session, String provider) throws Exception {
        mvc.perform(get("/oauth2/authorization/" + provider).session(session)).andExpect(status().is3xxRedirection());
        var login = (OAuth2AuthorizationRequest) session.getAttribute(OAuth2AuthorizationRequest.class.getName());
        if (provider.equals("google")) {
            var nonce = login.getAdditionalParameters().get("nonce");
            var now = java.time.Instant.now();
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("local").build(),
                    new JWTClaimsSet.Builder().subject("12345").audience("example").issuer("https://accounts.google.com")
                            .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                            .claim("nonce", wrongNonce ? "wrong" : nonce).build());
            jwt.sign(new RSASSASigner(providers.key));
            providers.googleReply = mapper.writeValueAsString(Map.of("access_token", "example", "token_type", "Bearer",
                    "expires_in", 300, "scope", "openid", "id_token", jwt.serialize()));
        }
        return login.getState();
    }

    /** 검증된 콜백은 로그인 여부와 무관하게 세션 번호를 바꾼다. */
    void social(MockHttpSession session, String provider, String expected) throws Exception {
        String state = start(session, provider);
        String before = session.getId();
        mvc.perform(get(CALLBACK + provider).session(session).param("state", state).param("code", "example")
                        .with(request -> {
                            request.setRequestedSessionId(before);
                            return request;
                        }))
                .andExpect(redirectedUrl(expected));
        assertThat(session.getId()).isNotEqualTo(before);
    }

    /** 화면에서 받은 제공자와 양식 번호 외에 계정 식별 정보가 나오지 않아야 한다. */
    String pending(MockHttpSession session, String provider) throws Exception {
        var response = mvc.perform(get(PENDING).session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.provider").value(provider)).andReturn();
        var data = mapper.readTree(response.getResponse().getContentAsByteArray()).get("data");
        assertThat(data.size()).isEqualTo(2);
        return data.get("signupId").asString();
    }

    /** 가입 화면과 같이 서버에 공개된 약관 중 가입 필수 두 판을 고른다. */
    List<Long> terms() throws Exception {
        var result = mvc.perform(get("/api/terms")).andExpect(status().isOk()).andReturn();
        var ids = mapper.readTree(result.getResponse().getContentAsByteArray()).get("data").valueStream()
                .filter(term -> Set.of("SERVICE", "SIGNUP_PRIVACY_CONSENT").contains(term.get("termsType").asString()))
                .map(term -> term.get("id").asLong()).toList();
        assertThat(ids).hasSize(2);
        return ids;
    }

    /** 제출 본문에 끼워 넣은 계정 정보는 무시하고 서버에 보관한 계정으로만 가입한다. */
    ResultActions signup(MockHttpSession session, String id, List<?> ids) throws Exception {
        var body = Map.of("signupId", id, "name", "  가입예시  ", "phone", "010-1234 5678", "agreedTermIds", ids,
                "provider", "OTHER", "providerUserId", "other", "memberId", 123);
        return mvc.perform(withCsrf(mvc, post("/api/members").session(session)
                .contentType("application/json").content(mapper.writeValueAsBytes(body))));
    }

    /** 저장에 실패해도 회원만 따로 남거나 다른 회원의 동의로 남지 않는지 본다. */
    void checkSaved(List<Long> ids) {
        long count = ids.isEmpty() ? 0 : 1;
        assertThat(db.queryForObject("select count(*) from member", Long.class)).isEqualTo(count);
        assertThat(db.queryForObject("select count(*) from member_social_account", Long.class)).isEqualTo(count);
        assertThat(db.queryForList("select terms_id from terms_agreement where member_id is not null", Long.class))
                .containsExactlyInAnyOrderElementsOf(ids);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kakao", "naver", "google"})
    @DisplayName("가입 뒤 같은 제공자로 다시 로그인해야 내 이름과 회원 번호 문자열만 확인할 수 있다")
    void roundTrip(String provider) throws Exception {
        var session = new MockHttpSession();
        String code = provider.toUpperCase(Locale.ROOT);
        social(session, provider, "/signup/social");
        String id = pending(session, code);
        var ids = terms();
        mvc.perform(post("/api/members").session(session)).andExpect(status().isForbidden());
        checkSaved(List.of());
        var joined = signup(session, id, List.of(ids.getFirst(), ids.getLast(), ids.getFirst()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.provider").value(code)).andReturn();
        var data = mapper.readTree(joined.getResponse().getContentAsByteArray()).get("data");
        assertThat(data.size()).isEqualTo(2);
        assertThat(db.queryForObject("""
                select member_id from member_social_account where provider=? and provider_user_id='12345'
                """, Long.class, code)).isEqualTo(data.get("id").asLong());
        checkSaved(ids);
        signup(session, id, ids).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        social(session, provider.equals("naver") ? "kakao" : "naver", "/signup/social");
        social(session, provider, "/login/complete");
        checkMe(session, data.get("id").asLong());
        assertThat(db.queryForObject("select phone from member where last_login_at is not null and email is null",
                String.class)).isEqualTo("01012345678");
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session)))
                .andExpect(status().isOk()).andExpect(cookie().maxAge("JSESSIONID", 0));
    }

    @Test
    @DisplayName("이름과 휴대폰번호가 같은 두 회원의 구분값은 다르고 같은 회원이 다시 로그인하면 같다")
    void accountKey() throws Exception {
        long kakao = signupMember("kakao");
        long naver = signupMember("naver");
        assertThat(naver).isNotEqualTo(kakao);

        var session = new MockHttpSession();
        social(session, "kakao", "/login/complete");
        checkMe(session, kakao);
        social(session, "naver", "/login/complete");
        checkMe(session, naver);

        var again = new MockHttpSession();
        social(again, "kakao", "/login/complete");
        checkMe(again, kakao);
    }

    /** 이름과 휴대폰번호가 같은 예시 회원을 가입시키고 가입 응답의 회원 번호를 읽는다. */
    long signupMember(String provider) throws Exception {
        var session = new MockHttpSession();
        social(session, provider, "/signup/social");
        var joined = signup(session, pending(session, provider.toUpperCase(Locale.ROOT)), terms())
                .andExpect(status().isOk()).andReturn();
        return mapper.readTree(joined.getResponse().getContentAsByteArray()).get("data").get("id").asLong();
    }

    /** 요청에 다른 번호를 넣어도 세션으로 확인한 회원의 이름과 구분값만 돌려준다. */
    void checkMe(MockHttpSession session, long id) throws Exception {
        var me = mvc.perform(get("/api/me").session(session).param("memberId", "123").param("accountKey", "456"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-store")))
                .andExpect(jsonPath("$.data.name").value("가입예시"))
                .andExpect(jsonPath("$.data.accountKey").isString())
                .andExpect(jsonPath("$.data.accountKey").value(Long.toString(id))).andReturn();
        assertThat(mapper.readTree(me.getResponse().getContentAsByteArray()).get("data").size()).isEqualTo(2);
    }

    @Test
    @DisplayName("구글의 서명이 맞아도 이번 요청의 nonce가 아니면 가입 대기가 생기지 않는다")
    void googleNonce() throws Exception {
        var session = new MockHttpSession();
        wrongNonce = true;
        String state = start(session, "google");
        mvc.perform(get(CALLBACK + "google").session(session).param("state", state).param("code", "example"))
                .andExpect(redirectedUrl(MemberSocialLogin.FAILURE));
        mvc.perform(get(PENDING).session(session)).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("관리자 로그인이 가입 대기를 지우고 회원용 로그아웃은 관리자 세션을 끝내지 않는다")
    void adminSwitch() throws Exception {
        var session = new MockHttpSession();
        social(session, "naver", "/signup/social");
        String id = pending(session, "NAVER");
        mvc.perform(loginRequest(mvc, "test-super", PASSWORD).session(session)).andExpect(status().isOk());
        signup(session, id, terms()).andExpect(status().isConflict());
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("다른 탭의 옛 양식은 새 대기를 지우지 않고 10분 뒤에는 조회와 제출 모두 거절한다")
    void expired() throws Exception {
        mvc.perform(post("/api/members")).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post("/api/members"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
        var session = new MockHttpSession();
        social(session, "kakao", "/signup/social");
        String old = pending(session, "KAKAO");
        social(session, "naver", "/signup/social");
        signup(session, old, terms()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
        clock.advance(Duration.ofMinutes(9));
        String id = pending(session, "NAVER");
        clock.advance(Duration.ofMinutes(1));
        signup(session, id, terms()).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
        mvc.perform(get(PENDING).session(session)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
        checkSaved(List.of());
    }

    @Test
    @DisplayName("이름과 휴대폰 형식 또는 약관 번호가 틀리면 저장하지 않고 같은 양식에서 고칠 수 있다")
    void invalid() throws Exception {
        var session = new MockHttpSession();
        social(session, "kakao", "/signup/social");
        String id = pending(session, "KAKAO");
        var ids = terms();
        for (String name : List.of("   ", "가".repeat(51), "예\u0000시", "예\n시", "\u0007")) {
            var body = Map.of("signupId", id, "name", name, "phone", "01112345678", "agreedTermIds", ids);
            mvc.perform(withCsrf(mvc, post("/api/members").session(session)
                            .contentType("application/json").content(mapper.writeValueAsBytes(body))))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.fieldErrors[*].field",
                            org.hamcrest.Matchers.containsInAnyOrder("name", "phone")));
        }
        signup(session, id, List.of(ids.getFirst(), ids.getLast() + 0.5)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("agreedTermIds"));
        checkSaved(List.of());
        assertThat(pending(session, "KAKAO")).isEqualTo(id);
    }

    @Test
    @DisplayName("가입용 판이 바뀌면 전부 취소하고 같은 양식에서 새 판에 동의하면 저장한다")
    void rollback() throws Exception {
        var session = new MockHttpSession();
        social(session, "naver", "/signup/social");
        String id = pending(session, "NAVER");
        var previous = terms();
        db.update("""
                insert into terms (terms_type, title, version, content_html, effective_at)
                values ('SIGNUP_PRIVACY_CONSENT', '가입', '시험 갱신', '<p>새 판</p>', '2026-12-01 12:01:00+09')
                """);
        clock.advance(Duration.ofMinutes(1));
        signup(session, id, previous).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("agreedTermIds"));
        checkSaved(List.of());
        assertThat(pending(session, "NAVER")).isEqualTo(id);
        var current = terms();
        assertThat(current).isNotEqualTo(previous);
        signup(session, id, current).andExpect(status().isOk());
        checkSaved(current);
    }

    @Test
    @DisplayName("같은 계정 두 세션에서 동시에 가입하면 회원·연결 하나와 필수 동의 둘만 남고 두 대기가 끝난다")
    void concurrent() throws Exception {
        var ready = new CyclicBarrier(2);
        var ids = terms();
        Callable<Integer> join = () -> {
            var session = new MockHttpSession();
            social(session, "kakao", "/signup/social");
            String id = pending(session, "KAKAO");
            ready.await(10, TimeUnit.SECONDS);
            var result = signup(session, id, ids);
            mvc.perform(get(PENDING).session(session)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
            int httpStatus = result.andReturn().getResponse().getStatus();
            if (httpStatus == 409) {
                result.andExpect(jsonPath("$.error.code").value("MEMBER_ALREADY_REGISTERED"));
            }
            return httpStatus;
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(join);
            var two = pool.submit(join);
            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        checkSaved(ids);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    @DisplayName("다른 탭의 대기 조회와 관리자 로그아웃은 가입 동의 저장이 끝날 때까지 기다린다")
    void otherTabDuringSignup(String method) throws Exception {
        var session = new MockHttpSession();
        social(session, "kakao", "/signup/social");
        String id = pending(session, "KAKAO");
        var ids = terms();
        var tab = new CountDownLatch(1);
        boolean logout = method.equals("POST");
        var other = logout ? withCsrf(mvc, post("/api/admin/logout")) : request(HttpMethod.valueOf(method), PENDING);
        other.session(session).with(request -> {
            tab.countDown();
            return request;
        });
        try (var pool = Executors.newFixedThreadPool(2); var lock = db.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try (var statement = lock.createStatement()) {
                statement.execute("lock table terms_agreement in share mode");
            }
            var join = pool.submit(() -> signup(session, id, ids));
            org.awaitility.Awaitility.await().until(() -> db.queryForObject("""
                    select exists(select 1 from pg_locks where relation='terms_agreement'::regclass and not granted)
                    """, Boolean.class));
            var end = pool.submit(() -> mvc.perform(other));
            assertThat(tab.await(5, TimeUnit.SECONDS)).isTrue();
            Assertions.assertThrows(TimeoutException.class, () -> end.get(300, TimeUnit.MILLISECONDS));
            assertThat(session.isInvalid()).isFalse();
            lock.rollback();
            join.get(10, TimeUnit.SECONDS).andExpect(status().isOk());
            end.get(10, TimeUnit.SECONDS).andExpect(logout ? status().isOk() : status().isConflict());
            assertThat(session.isInvalid()).isEqualTo(logout);
        }
        checkSaved(ids);
    }
}
