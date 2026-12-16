package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.service.*;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.sun.net.httpserver.HttpServer;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.*;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, MemberLoginApiTest.Providers.class})
@Sql("/member/fixtures.sql")
@Sql(scripts = "/member/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class MemberLoginApiTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MemberSessions sessions;
    @Autowired MemberSocialLogin loginHandler;
    @Autowired Stub stub;
    @Autowired JsonMapper mapper;
    @Autowired MovableClockConfig.MovableClock clock;
    @MockitoBean MemberSignupAgreements agreements;
    static final String PENDING = "/api/members/signup-pending";
    static final String LOGIN = "/oauth2/authorization/";
    static final String CALLBACK = "/login/oauth2/code/";

    /** 제공자만 모의 서버로 바꾸고 state, 코드 교환, 사용자 정보 조회는 실제 필터로 확인한다. */
    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {
        /** 시험용 웹 서버와 서명 키를 만든다. */
        @Bean(destroyMethod = "stop")
        Stub providerServer() throws Exception {
            return new Stub();
        }

        /** 인증 요청 주소를 제외한 모든 외부 호출을 로컬 서버로 한정한다. */
        @Bean @Primary
        ClientRegistrationRepository testClients(Stub stub, MemberOAuth settings) {
            var env = new org.springframework.mock.env.MockEnvironment();
            var clients = new ArrayList<ClientRegistration>();
            for (String name : List.of("google", "kakao", "naver")) {
                env.setProperty("ieum.social." + name + ".id", "example");
                env.setProperty("ieum.social." + name + ".secret", "example");
                var client = settings.registrations(env).findByRegistrationId(name);
                String url = "http://127.0.0.1:" + stub.server.getAddress().getPort();
                clients.add(ClientRegistration.withClientRegistration(client)
                        .jwkSetUri(url + "/keys").tokenUri(url + "/" + name + "-token")
                        .userInfoUri(url + "/" + name).build());
            }
            return new InMemoryClientRegistrationRepository(clients);
        }
    }

    static class Stub {
        final HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);

        final RSAKey key = new RSAKeyGenerator(2048).keyID("local").generate();
        volatile String googleReply;

        Stub() throws Exception {
            reply("/keys", new JWKSet(key.toPublicJWK()).toString());
            reply("/google-token", "");
            for (String provider : List.of("kakao", "naver")) {
                reply("/" + provider + "-token", "{\"access_token\":\"example\",\"token_type\":\"Bearer\",\"expires_in\":300}");
            }
            reply("/kakao", "{\"id\":12345,\"nickname\":\"private\"}");
            reply("/naver", "{\"response\":{\"id\":\"12345\"}}");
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
        public void stop() {
            server.stop(0);
        }
    }

    /** 시험 전용 컨테이너에서 이 클래스가 넣은 행을 정리한다. */
    @AfterEach
    void cleanup() {
        clock.reset();
        db.update("delete from member_social_account");
        db.update("delete from member");
    }

    /** 로그인 시작 응답에서 제공자에 보낸 state를 읽는다. */
    String start(MockHttpSession session, String provider) throws Exception {
        var result = mvc.perform(get(LOGIN + provider).param("action", "other").session(session))
                .andExpect(status().is3xxRedirection()).andReturn();
        var params = UriComponentsBuilder.fromUri(URI.create(result.getResponse().getRedirectedUrl()))
                .build().getQueryParams();
        assertThat(java.net.URLDecoder.decode(params.getFirst("redirect_uri"), StandardCharsets.UTF_8))
                .isEqualTo("http://localhost" + CALLBACK + provider);
        if (provider.equals("google")) {
            assertThat(params.getFirst("scope")).isEqualTo("openid");
            String nonce = java.net.URLDecoder.decode(params.getFirst("nonce"), StandardCharsets.UTF_8);
            var now = java.time.Instant.now();
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("local").build(),
                    new JWTClaimsSet.Builder().subject("321").audience("example").issuer("https://accounts.google.com")
                            .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(300)))
                            .claim("nonce", wrongNonce ? "wrong" : nonce).build());
            jwt.sign(new RSASSASigner(stub.key));
            stub.googleReply = mapper.writeValueAsString(Map.of("access_token", "example", "token_type", "Bearer",
                    "expires_in", 300, "scope", "openid", "id_token", jwt.serialize()));
        } else {
            assertThat(params.getFirst("scope")).isNull();
        }
        // 브라우저가 보낸 쿼리 값을 서블릿이 한 번 해석한 뒤 .param()으로 받는다.
        return java.net.URLDecoder.decode(params.getFirst("state"), StandardCharsets.UTF_8);
    }

    /** 검증된 콜백은 로그인 여부와 무관하게 세션 번호를 바꾼다. */
    void social(MockHttpSession session, String provider, String expected) throws Exception {
        String state = start(session, provider);
        String before = session.getId();
        mvc.perform(get(CALLBACK + provider).session(session).param("state", state).param("code", "example")
                        .with(request -> {
                            request.setRequestedSessionId(before);
                            return request;
                        })
                        .param("redirect", "//example.invalid"))
                .andExpect(redirectedUrl(expected));
        assertThat(session.getId()).isNotEqualTo(before);
    }

    /** 가입 대기에는 응답 두 칸만 있다. */
    String pending(MockHttpSession session) throws Exception {
        var response = mvc.perform(get(PENDING).session(session)).andExpect(status().isOk()).andReturn();
        var data = mapper.readTree(response.getResponse().getContentAsByteArray()).get("data");
        assertThat(data.size()).isEqualTo(2);
        return data.get("signupId").asString();
    }

    /** 화면이 끼워 넣은 제공자와 회원 번호는 쓰지 않는다. */
    ResultActions signup(MockHttpSession session, String signupId) throws Exception {
        String body = """
                {"signupId":"%s","name":"  예시  ","phone":"010-1234 5678","agreedTermIds":[1,2],
                 "provider":"GOOGLE","memberId":123}
                """.formatted(signupId);
        return mvc.perform(withCsrf(mvc, post("/api/members").session(session)
                .contentType("application/json").content(body)));
    }

    private boolean wrongNonce;

    @Test
    @DisplayName("등록되지 않은 로그인이나 세션 없는 콜백을 거절하고 기존 가입 대기는 유지한다")
    void unknown() throws Exception {
        for (String path : List.of(LOGIN + "unknown", CALLBACK + "naver")) {
            var result = mvc.perform(get(path)).andExpect(redirectedUrl(MemberSocialLogin.FAILURE)).andReturn();
            assertThat(result.getRequest().getSession(false)).isNull();
        }
        var session = new MockHttpSession();
        social(session, "naver", "/signup/social");
        String before = pending(session);
        mvc.perform(get(LOGIN + "unknown").session(session)).andExpect(redirectedUrl(MemberSocialLogin.FAILURE));
        mvc.perform(withCsrf(mvc, post("/api/admin/logout").session(session))).andExpect(status().isUnauthorized());
        assertThat(pending(session)).isEqualTo(before);
    }

    @Test
    @DisplayName("구글은 서명과 nonce를 확인하고 프로필을 다시 조회하지 않는다")
    void signedGoogle() throws Exception {
        var session = new MockHttpSession();
        social(session, "google", "/signup/social");
        pending(session);
        wrongNonce = true;
        String state = start(session, "google");
        mvc.perform(get(CALLBACK + "google").session(session).param("state", state).param("code", "example"))
                .andExpect(redirectedUrl(MemberSocialLogin.FAILURE));
        mvc.perform(get(PENDING).session(session)).andExpect(status().isConflict());
    }

    @Test
    @DisplayName("구글은 검증을 마친 ID 토큰의 sub로만 가입 대기를 만들고 원본 인증은 세션에 남기지 않는다")
    void google() throws Exception {
        var claims = Map.<String, Object>of("sub", "12345", "email", "unused@example.invalid");
        var idToken = new OidcIdToken("example", clock.instant(), clock.instant().plusSeconds(60), claims);
        var user = new DefaultOidcUser(List.of(), idToken);
        var request = new MockHttpServletRequest();
        var response = new MockHttpServletResponse();
        var session = new MockHttpSession();
        request.setSession(session);
        try {
            loginHandler.success(request, response, new OAuth2AuthenticationToken(user, List.of(), "google"));
            assertThat(response.getRedirectedUrl()).isEqualTo("/signup/social");
            assertThat(session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
            signup(session, pending(session)).andExpect(status().isOk());
            assertThat(db.queryForObject("select provider_user_id from member_social_account where provider = 'GOOGLE'",
                    String.class)).isEqualTo("12345");
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("관리자 로그인은 이전 가입 대기를 지우며 회원 로그아웃으로 관리자 세션을 끝내지 못한다")
    void adminSwitch() throws Exception {
        var session = new MockHttpSession();
        social(session, "naver", "/signup/social");
        String id = pending(session);
        mvc.perform(loginRequest(mvc, "test-super", PASSWORD).session(session)).andExpect(status().isOk());
        signup(session, id).andExpect(status().isConflict());
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("첫 소셜 로그인으로 관리자 권한이 사라지고 가입 후 다시 로그인해야 내 정보만 읽는다")
    void roundTrip() throws Exception {
        var session = login(mvc, "test-super");
        mvc.perform(get("/api/me").session(session)).andExpect(status().isForbidden());
        social(session, "kakao", "/signup/social");
        assertThat(session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY)).isNull();
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        String id = pending(session);
        mvc.perform(post("/api/members").session(session)).andExpect(status().isForbidden());
        signup(session, id).andExpect(status().isOk()).andExpect(jsonPath("$.data.provider").value("KAKAO"));
        signup(session, id).andExpect(status().isConflict());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        social(session, "naver", "/signup/social");
        social(session, "kakao", "/login/complete");
        mvc.perform(get("/api/me").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("예시")).andExpect(jsonPath("$.data.phone").doesNotExist());
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post("/api/admin/logout").session(session))).andExpect(status().isForbidden());
        assertThat(db.queryForObject("select phone from member where last_login_at is not null and email is null",
                String.class)).isEqualTo("01012345678");
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session)))
                .andExpect(status().isOk()).andExpect(cookie().maxAge("JSESSIONID", 0));
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    @DisplayName("다른 탭·다른 제공자·잘못된 state와 정확히 10분 된 대기를 거절한다")
    void expired() throws Exception {
        var session = new MockHttpSession();
        social(session, "kakao", "/signup/social");
        String old = pending(session);
        String state = start(session, "google");
        mvc.perform(get(PENDING).session(session)).andExpect(status().isConflict());
        mvc.perform(get(CALLBACK + "naver").param("code","x").param("state",state).session(session))
                .andExpect(redirectedUrl(MemberSocialLogin.FAILURE));
        mvc.perform(get(CALLBACK + "kakao").param("code","x").param("state","wrong").session(session))
                .andExpect(redirectedUrl(MemberSocialLogin.FAILURE));
        social(session, "naver", "/signup/social");
        signup(session, old).andExpect(status().isConflict());
        clock.advance(Duration.ofMinutes(9));
        String id = pending(session);
        clock.advance(Duration.ofMinutes(1));
        signup(session, id).andExpect(jsonPath("$.error.code").value("MEMBER_SIGNUP_EXPIRED"));
        mvc.perform(get(PENDING).session(session)).andExpect(status().isConflict());
        verifyNoInteractions(agreements);
    }

    @Test
    @DisplayName("가입 동의 기록이 실패하면 회원·연결을 모두 되돌리고 가입 대기에서 다시 시도할 수 있다")
    void rollback() throws Exception {
        var session = new MockHttpSession();
        social(session, "naver", "/signup/social");
        doThrow(BusinessException.invalidField("agreedTermIds", "다시 동의해 주세요."))
                .when(agreements).record(anyLong(), eq(List.of(1L, 2L)));
        signup(session, pending(session)).andExpect(status().isBadRequest());
        assertThat(db.queryForObject("select count(*) from member", Long.class)).isZero();
        assertThat(db.queryForObject("select count(*) from member_social_account", Long.class)).isZero();
        pending(session);
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session))).andExpect(status().isOk());
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    @DisplayName("가입 저장 중 다른 탭에서 로그아웃해도 세션이 먼저 사라지지 않는다")
    void logoutDuringSignup() throws Exception {
        var session = new MockHttpSession();
        social(session, "kakao", "/signup/social");
        String id = pending(session);
        var recording = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var secondTab = new CountDownLatch(1);
        doAnswer(call -> {
            recording.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return null;
        }).when(agreements).record(anyLong(), anyList());
        var logout = withCsrf(mvc, post("/api/members/logout").session(session)).with(req -> {
            secondTab.countDown();
            return req;
        });
        try (var pool = Executors.newFixedThreadPool(2)) {
            var signup = pool.submit(() -> signup(session, id));
            assertThat(recording.await(10, TimeUnit.SECONDS)).isTrue();
            var end = pool.submit(() -> mvc.perform(logout));
            try {
                assertThat(secondTab.await(5, TimeUnit.SECONDS)).isTrue();
                org.junit.jupiter.api.Assertions.assertThrows(TimeoutException.class,
                        () -> end.get(300, TimeUnit.MILLISECONDS));
                assertThat(session.isInvalid()).isFalse();
            } finally {
                release.countDown();
            }
            signup.get(10, TimeUnit.SECONDS).andExpect(status().isOk());
            // 가입을 마치면 대기와 회원 로그인 정보가 모두 없다.
            end.get(10, TimeUnit.SECONDS).andExpect(status().isUnauthorized());
        }
    }

    @Test
    @DisplayName("같은 계정이 두 세션에서 동시에 가입해도 회원과 연결이 한 건이고 동의 기록도 한 번만 부른다")
    void concurrent() throws Exception {
        var ready = new CyclicBarrier(2);
        Callable<Integer> join = () -> {
            var session = new MockHttpSession();
            sessions.begin(session, Provider.KAKAO, "12345");
            String id = pending(session);
            ready.await(10, TimeUnit.SECONDS);
            return signup(session, id).andReturn().getResponse().getStatus();
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            var one = pool.submit(join);
            var two = pool.submit(join);
            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(200, 409);
        }
        assertThat(db.queryForObject("select count(*) from member", Long.class)).isOne();
        assertThat(db.queryForObject("select count(*) from member_social_account", Long.class)).isOne();
        verify(agreements).record(anyLong(), eq(List.of(1L, 2L)));
    }

    @Test
    @DisplayName("12시간 경과·회원 사용 중지 시 세션을 끝내고 회원의 신청을 비회원으로 넘기지 않는다")
    void disabled() throws Exception {
        var session = new MockHttpSession();
        social(session, "kakao", "/signup/social");
        signup(session, pending(session)).andExpect(status().isOk());
        social(session, "kakao", "/login/complete");
        clock.advance(Duration.ofHours(12));
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        assertThat(session.isInvalid()).isTrue();
        var next = new MockHttpSession();
        social(next, "kakao", "/login/complete");
        db.update("update member set status='DISABLED'");
        mvc.perform(withCsrf(mvc, post("/api/reservations").session(next))).andExpect(status().isUnauthorized());
        assertThat(next.isInvalid()).isTrue();
        social(new MockHttpSession(), "kakao", MemberSocialLogin.FAILURE);
    }
}
