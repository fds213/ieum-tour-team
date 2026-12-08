package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.PASSWORD;
import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.loginRequest;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.AdminLogin;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 관리자 로그인과 세션 확인(docs/api/member.md 1.3–1.5·1.7, 구조는 이슈 #47). 시험용 관리자는 시험마다 새로 넣는다.
 * 시계는 옮길 수 있고(처음 2026-12-01 12:00 한국 시간), 비밀번호를 견준 횟수를 센다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, AdminLoginApiTest.CountingEncoderConfig.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminLoginApiTest {

    static final String FAILED_MESSAGE = "아이디 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다.";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    DataSource dataSource;

    @Autowired
    MovableClock clock;

    @Autowired
    CountingPasswordEncoder passwordEncoder;

    @BeforeEach
    void reset() {
        clock.reset();
        passwordEncoder.reset();
    }

    @Test
    @DisplayName("5번 틀리면 10분 잠기고(틀릴 때마다 DB 횟수가 하나씩), 잠긴 동안은 맞는 비밀번호도 실패, 10분이 지나면 로그인된다")
    void lockAfterFiveFailures() throws Exception {
        for (int i = 1; i <= 4; i++) {
            loginFails("test-super", "wrong-password");
            assertThat(failedCount(9001)).isEqualTo(i);
        }
        loginFails("test-super", "wrong-password");
        assertThat(failedCount(9001)).isZero();
        assertThat(instant(9001, "locked_until")).isEqualTo(FixedClockConfig.NOW.plus(Duration.ofMinutes(10)));

        clock.advance(Duration.ofMinutes(9).plusSeconds(59));
        loginFails("test-super", PASSWORD);
        loginFails("test-super", "wrong-password");
        assertThat(failedCount(9001)).as("잠긴 동안은 세지 않는다").isZero();

        clock.advance(Duration.ofSeconds(1));
        login(mockMvc, "test-super");
        assertThat(instant(9001, "locked_until")).isNull();
        assertThat(instant(9001, "last_login_at")).isEqualTo(clock.instant());
    }

    @Test
    @DisplayName("로그인에 성공하면 틀린 횟수가 0이 된다")
    void successResetsFailedCount() throws Exception {
        loginFails("test-super", "wrong-password");
        loginFails("test-super", "wrong-password");
        login(mockMvc, "test-super");
        assertThat(failedCount(9001)).isZero();
    }

    @Test
    @DisplayName("같은 계정에 틀린 로그인 8개를 한꺼번에 보내도 실제 해시와 견주는 것은 5번이고, 잠긴 뒤의 요청은 횟수를 더하지 않는다")
    void concurrentFailures() throws Exception {
        Cookie csrf = csrfCookie(mockMvc);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> statuses = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            statuses.add(pool.submit(() -> {
                start.await();
                return mockMvc.perform(withCsrf(
                                post("/api/admin/login").param("username", "test-super").param("password", "wrong"),
                                csrf))
                        .andReturn().getResponse().getStatus();
            }));
        }
        start.countDown();
        for (Future<Integer> status : statuses) {
            assertThat(status.get()).isEqualTo(401);
        }
        pool.shutdown();

        assertThat(passwordEncoder.realHashMatches.get()).isEqualTo(5);
        assertThat(failedCount(9001)).isZero();
        assertThat(instant(9001, "locked_until")).isEqualTo(FixedClockConfig.NOW.plus(Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("없는 아이디·틀린 비밀번호·잠김·사용 중지·SUPER가 아닌 역할·기간이 지난 임시 비밀번호(기간 칸이 빈 것 포함)는 같은 응답이고, 모두 비밀번호를 한 번 견준다. 기간이 지난 임시 비밀번호는 맞든 틀리든 실제 해시와 견주지 않고 앞서 쌓인 틀린 횟수를 그대로 둔다")
    void failuresLookTheSame() throws Exception {
        jdbcTemplate.update("update admin_user set locked_until = ? where id = 9002",
                OffsetDateTime.ofInstant(FixedClockConfig.NOW.plusSeconds(60), ZoneOffset.UTC));
        String[][] cases = {
            {"no-such-admin", PASSWORD}, {"ad\u0000min", PASSWORD}, {"test-super", "wrong-password"},
            {"test-super2", PASSWORD}, {"test-super2", "wrong-password"}, {"test-disabled", PASSWORD},
            {"test-disabled", "wrong-password"}, {"test-product", PASSWORD}, {"test-product", "wrong-password"}
        };
        for (String[] attempt : cases) {
            int before = passwordEncoder.allMatches.get();
            loginFails(attempt[0], attempt[1]);
            assertThat(passwordEncoder.allMatches.get() - before).as(attempt[0]).isEqualTo(1);
        }
        assertThat(failedCount(9005)).as("SUPER가 아닌 역할은 세지 않는다").isZero();
        assertThat(failedCount(9003)).isZero();
        assertThat(failedCount(9002)).as("잠긴 동안은 세지 않는다").isZero();

        // 기간이 바로 지금 끝난 것(그 시각과 같으면 지난 것 — member.md 1.4)과 기간 칸이 빈 것. 앞서 틀린 횟수 2를 넣어 둔다.
        jdbcTemplate.update("update admin_user set failed_login_count = 2 where id = 9004");
        for (String expiresAt : List.of("'2026-12-01 12:00:00+09'", "null")) {
            jdbcTemplate.update("update admin_user set temporary_password_expires_at = " + expiresAt + " where id = 9004");
            for (String password : List.of(PASSWORD, "wrong-password")) {
                int all = passwordEncoder.allMatches.get();
                int real = passwordEncoder.realHashMatches.get();
                loginFails("test-temp", password);
                assertThat(passwordEncoder.allMatches.get() - all).as(expiresAt + " " + password).isEqualTo(1);
                assertThat(passwordEncoder.realHashMatches.get() - real).as("실제 해시와는 견주지 않는다").isZero();
            }
        }
        assertThat(failedCount(9004)).as("세지 않고 앞서 쌓인 횟수를 그대로 둔다").isEqualTo(2);
    }

    @Test
    @DisplayName("빈 비밀번호는 계정을 찾지 않고 같은 실패로 끝나며, 틀린 횟수로 세지 않는다")
    void emptyPassword() throws Exception {
        loginFails("test-super", "");
        loginFails("no-such-admin", "");
        assertThat(failedCount(9001)).isZero();
        assertThat(passwordEncoder.allMatches.get()).isZero();
    }

    @Test
    @DisplayName("아이디 앞뒤의 빈칸은 지우고 찾는다")
    void loginIdIsTrimmed() throws Exception {
        mockMvc.perform(loginRequest(mockMvc, "  test-super ", PASSWORD)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인하면 세션 번호가 바뀐다")
    void sessionIdChanges() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String before = session.getId();
        // 브라우저처럼 그 세션 번호를 들고 온 요청으로 한다(MockMvc는 따로 적지 않으면 들고 온 번호가 없다고 본다).
        MockHttpSession after = (MockHttpSession) mockMvc.perform(loginRequest(mockMvc, "test-super", PASSWORD)
                        .session(session)
                        .with(request -> {
                            request.setRequestedSessionId(before);
                            return request;
                        }))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);
        assertThat(after.getId()).isNotEqualTo(before);
    }

    @Test
    @DisplayName("DB의 SUPER로 로그인하면 내 정보와 다른 관리자 API가 통과하고, 번호는 DB의 id다. 응답에 비밀번호 해시가 없다")
    void superPasses() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        mockMvc.perform(get("/api/admin/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(9001))
                .andExpect(jsonPath("$.data.loginId").value("test-super"))
                .andExpect(jsonPath("$.data.name").value("시험 관리자"))
                .andExpect(jsonPath("$.data.role").value("SUPER"))
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(false))
                .andExpect(content().string(not(containsString("$2a$"))))
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
        mockMvc.perform(get("/api/admin/categories").session(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("로그인한 뒤 DB에서 역할이 SUPER가 아니게 바뀌면 다음 관리자 API가 401이고, 되돌려도 그 세션은 끝났다")
    void roleChangeEndsSession() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        jdbcTemplate.update("update admin_user set role = 'PRODUCT' where id = 9001");
        expectUnauthorized(session);
        jdbcTemplate.update("update admin_user set role = 'SUPER' where id = 9001");
        expectUnauthorized(session);
    }

    @Test
    @DisplayName("사용 중지면 판 번호가 같아도 401이고, 판 번호를 올린 뒤 다시 사용으로 바꾸면 한 번도 부르지 않은 세션도 첫 요청이 401이다")
    void disableEndsSessions() throws Exception {
        MockHttpSession first = login(mockMvc, "test-super");
        MockHttpSession second = login(mockMvc, "test-super");
        jdbcTemplate.update("update admin_user set status = 'DISABLED' where id = 9001");
        expectUnauthorized(first);
        jdbcTemplate.update(
                "update admin_user set status = 'ACTIVE', session_version = session_version + 1 where id = 9001");
        expectUnauthorized(second);
    }

    @Test
    @DisplayName("끝난 세션의 GET이 아닌 요청은 CSRF 값이 맞으면 401, 없으면 403이고, 401 응답은 XSRF-TOKEN 쿠키를 지우지 않아 그 값으로 바로 다시 로그인할 수 있다")
    void endedSessionKeepsCsrfCookie() throws Exception {
        MvcResult login = mockMvc.perform(loginRequest(mockMvc, "test-super", PASSWORD))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        Cookie csrf = AdminLogin.latestCsrfCookie(login.getResponse());
        jdbcTemplate.update("update admin_user set session_version = session_version + 1 where id = 9001");
        mockMvc.perform(post("/api/admin/products").session(session).cookie(csrf))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mockMvc.perform(withCsrf(post("/api/admin/products").session(session), csrf))
                .andExpect(status().isUnauthorized())
                .andExpect(cookie().doesNotExist("XSRF-TOKEN"));
        mockMvc.perform(withCsrf(post("/api/admin/login").param("username", "test-super").param("password", PASSWORD),
                        csrf))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("임시 비밀번호 계정은 내 정보·로그아웃만 되고, 다른 관리자 API와 방식이 다른 POST /api/admin/me 는 403")
    void temporaryPasswordBlocks() throws Exception {
        MockHttpSession session = login(mockMvc, "test-temp");
        mockMvc.perform(get("/api/admin/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(true));
        expectPasswordChangeRequired(mockMvc.perform(get("/api/admin/categories").session(session)));
        expectPasswordChangeRequired(mockMvc.perform(withCsrf(mockMvc, post("/api/admin/me").session(session))));
        // 본문 없이 보내 400이다. 이 필터가 막지 않는 것만 본다(바꾸는 시험은 AdminPasswordChangeApiTest).
        mockMvc.perform(withCsrf(mockMvc, put("/api/admin/me/password").session(session)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value(not("ADMIN_PASSWORD_CHANGE_REQUIRED")));
        mockMvc.perform(withCsrf(mockMvc, post("/api/admin/logout").session(session))).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("다른 트랜잭션이 계정 행을 잡고 있으면 로그인은 3초 뒤 LOGIN_FAILED로 끝나고 틀린 횟수는 그대로다")
    void lockWaitLimit() throws Exception {
        loginFails("test-super", "wrong-password");
        var request = loginRequest(mockMvc, "test-super", "wrong-password");
        ExecutorService pool = Executors.newSingleThreadExecutor();
        long elapsed;
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            try {
                statement.execute("select id from admin_user where id = 9001 for update");
                long started = System.nanoTime();
                // 상한이 듣지 않으면 로그인이 끝없이 기다리므로, 시험 쪽에서 8초까지만 기다린다.
                Future<?> result = pool.submit(() -> {
                    mockMvc.perform(request)
                            .andExpect(status().isUnauthorized())
                            .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"));
                    return null;
                });
                result.get(8, TimeUnit.SECONDS);
                elapsed = Duration.ofNanos(System.nanoTime() - started).toMillis();
            } finally {
                other.rollback();
                pool.shutdownNow();
            }
        }
        assertThat(elapsed).isBetween(2_900L, 5_000L);
        assertThat(passwordEncoder.allMatches.get()).as("앞서 틀린 1번만 견줬다 — 잠금을 못 얻은 요청은 견주지 않는다").isEqualTo(1);
        assertThat(failedCount(9001)).as("앞서 틀린 1번 그대로").isEqualTo(1);
        assertThat(instant(9001, "last_login_at")).isNull();
    }

    /** 로그인이 401 LOGIN_FAILED와 정해진 문장으로 끝나는지 본다. */
    void loginFails(String loginId, String password) throws Exception {
        mockMvc.perform(loginRequest(mockMvc, loginId, password))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"))
                .andExpect(jsonPath("$.error.message").value(FAILED_MESSAGE));
    }

    /** 이 세션으로 관리자 API를 부르면 401 UNAUTHORIZED 인지 본다. */
    void expectUnauthorized(MockHttpSession session) throws Exception {
        mockMvc.perform(get("/api/admin/categories").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    /** 403 ADMIN_PASSWORD_CHANGE_REQUIRED 인지 본다. */
    static void expectPasswordChangeRequired(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ADMIN_PASSWORD_CHANGE_REQUIRED"));
    }

    /** DB의 틀린 횟수. */
    int failedCount(long id) {
        return jdbcTemplate.queryForObject("select failed_login_count from admin_user where id = ?", Integer.class, id);
    }

    /** DB의 일시 칸(잠금이 풀리는 시각 등). 비었으면 null. */
    Instant instant(long id, String column) {
        OffsetDateTime value = jdbcTemplate.queryForObject(
                "select " + column + " from admin_user where id = ?", OffsetDateTime.class, id);
        return value == null ? null : value.toInstant();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class CountingEncoderConfig {

        /** 서버의 비밀번호 확인기 대신 쓰인다. */
        @Bean
        @Primary
        CountingPasswordEncoder countingPasswordEncoder() {
            return new CountingPasswordEncoder();
        }
    }

    /** 실제 BCrypt로 견주면서, 모두 몇 번·시험용 관리자의 실제 해시와 몇 번 견줬는지 센다. */
    static class CountingPasswordEncoder implements PasswordEncoder {

        private final BCryptPasswordEncoder delegate = new BCryptPasswordEncoder();
        final AtomicInteger allMatches = new AtomicInteger();
        final AtomicInteger realHashMatches = new AtomicInteger();

        /** 센 것을 0으로. */
        void reset() {
            allMatches.set(0);
            realHashMatches.set(0);
        }

        /** 해시를 만든다. */
        @Override
        public String encode(CharSequence rawPassword) {
            return delegate.encode(rawPassword);
        }

        /** 견주고 센다. */
        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            allMatches.incrementAndGet();
            if (AdminLogin.PASSWORD_HASH.equals(encodedPassword)) {
                realHashMatches.incrementAndGet();
            }
            return delegate.matches(rawPassword, encodedPassword);
        }
    }
}
