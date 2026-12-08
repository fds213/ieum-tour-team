package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.PASSWORD;
import static com.ieumtour.support.AdminLogin.PASSWORD_HASH;
import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.loginRequest;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.AdminLoginApiTest.CountingPasswordEncoder;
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
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * 관리자 비밀번호 바꾸기(docs/api/member.md A-01 비밀번호 바꾸기·1.3–1.5·1.7, 구조는 이슈 #47, 일은 이슈 #52).
 * 시험용 관리자는 시험마다 새로 넣는다. 시계는 옮길 수 있고, 비밀번호를 견준 횟수를 센다(로그인 시험과 같은 설정이라 시험 문맥을 같이 쓴다).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class, AdminLoginApiTest.CountingEncoderConfig.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminPasswordChangeApiTest {

    static final String NEW_PASSWORD = "new-password-2026";

    static final String SESSION_CONTEXT = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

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

    @Autowired
    JsonMapper jsonMapper;

    @BeforeEach
    void reset() {
        clock.reset();
        passwordEncoder.reset();
    }

    @Test
    @DisplayName("로그인 2번·바꾸기 3번을 틀리면 잠기고(틀릴 때마다 DB 횟수가 하나씩), 잠긴 동안은 맞는 지금 비밀번호도 MISMATCH·맞는 로그인도 실패이며 횟수·잠금 시각은 그대로, 바꾸던 세션의 내 정보는 된다")
    void mixedFailuresLock() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        loginFails("test-super", "wrong-password");
        loginFails("test-super", "wrong-password");
        assertThat(failedCount()).isEqualTo(2);
        for (int expected = 3; expected <= 4; expected++) {
            currentPasswordMismatch(change(session, "wrong-password", NEW_PASSWORD));
            assertThat(failedCount()).isEqualTo(expected);
        }
        currentPasswordMismatch(change(session, "wrong-password", NEW_PASSWORD));
        Instant lockedUntil = FixedClockConfig.NOW.plus(Duration.ofMinutes(10));
        assertThat(failedCount()).isZero();
        assertThat(instant("locked_until")).isEqualTo(lockedUntil);

        currentPasswordMismatch(change(session, PASSWORD, NEW_PASSWORD));
        loginFails("test-super", PASSWORD);
        assertThat(failedCount()).isZero();
        assertThat(instant("locked_until")).isEqualTo(lockedUntil);
        assertThat(passwordHash()).isEqualTo(PASSWORD_HASH);
        mockMvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());

        clock.advance(Duration.ofMinutes(10));
        change(session, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
    }

    @Test
    @DisplayName("바꾸면 틀린 횟수 0·잠금 비움·마지막 로그인 시각 그대로·임시 비밀번호 풀림(기간 칸도 비움)·판 번호 1 올림이고, 바꾼 세션만 남고 같은 관리자의 다른 세션은 401, 새 비밀번호로만 로그인된다")
    void successKeepsOnlyThisSession() throws Exception {
        MockHttpSession changing = login(mockMvc, "test-super");
        MockHttpSession other = login(mockMvc, "test-super");
        Instant lastLogin = instant("last_login_at");
        jdbcTemplate.update("update admin_user set failed_login_count = 3, locked_until = ?,"
                        + " password_change_required = true, temporary_password_expires_at = ? where id = 9001",
                OffsetDateTime.ofInstant(FixedClockConfig.NOW.minusSeconds(60), ZoneOffset.UTC),
                OffsetDateTime.ofInstant(FixedClockConfig.NOW.plus(Duration.ofHours(24)), ZoneOffset.UTC));
        clock.advance(Duration.ofMinutes(1));

        change(changing, PASSWORD, NEW_PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist())
                .andExpect(content().string(not(containsString("$2a$"))));

        assertThat(failedCount()).isZero();
        assertThat(instant("locked_until")).isNull();
        assertThat(instant("last_login_at")).isEqualTo(lastLogin);
        assertThat(column("password_change_required", Boolean.class)).isFalse();
        assertThat(instant("temporary_password_expires_at")).isNull();
        assertThat(column("session_version", Integer.class)).isEqualTo(1);
        assertThat(column("updated_by", Long.class)).isEqualTo(9001L);
        assertThat(passwordHash()).isNotEqualTo(PASSWORD_HASH).doesNotContain(NEW_PASSWORD);

        mockMvc.perform(get("/api/admin/categories").session(changing)).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/categories").session(other))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        loginFails("test-super", PASSWORD);
        mockMvc.perform(loginRequest(mockMvc, "test-super", NEW_PASSWORD)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("지금 비밀번호가 틀리면 새 비밀번호가 실제 지금 비밀번호와 같아도 ADMIN_CURRENT_PASSWORD_MISMATCH이고 횟수가 하나 는다")
    void wrongCurrentEvenIfNewIsRealPassword() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        currentPasswordMismatch(change(session, "wrong-password", PASSWORD));
        assertThat(failedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("새 비밀번호가 길이·글자·아이디 규칙에 어긋나면 지금 비밀번호를 보기 전에 400 INVALID_INPUT(newPassword)이고, 지금 비밀번호와 같으면 맞힌 뒤 같은 400이다. 둘 다 횟수를 세지 않는다")
    void newPasswordRules() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        passwordEncoder.reset();
        String[][] cases = {
            {"short-pw1", "10자 이상 64자 이하로 입력해 주세요."},
            {"a".repeat(65), "10자 이상 64자 이하로 입력해 주세요."},
            {"한글이섞인비밀번호password", "영문·숫자·키보드 특수문자만 쓸 수 있습니다. 한글과 빈칸은 쓸 수 없습니다."},
            {"has a space", "영문·숫자·키보드 특수문자만 쓸 수 있습니다. 한글과 빈칸은 쓸 수 없습니다."},
            {"test-super", "아이디와 다른 비밀번호를 입력해 주세요."}
        };
        for (String[] attempt : cases) {
            invalidField(change(session, "wrong-password", attempt[0]), "newPassword", attempt[1]);
        }
        assertThat(passwordEncoder.allMatches.get()).as("규칙에 어긋나면 지금 비밀번호를 견주지 않는다").isZero();

        invalidField(change(session, PASSWORD, PASSWORD), "newPassword", "지금 비밀번호와 다른 비밀번호를 입력해 주세요.");
        invalidField(change(session, "", NEW_PASSWORD), "currentPassword", "지금 비밀번호를 입력해 주세요.");
        assertThat(failedCount()).isZero();
        assertThat(passwordHash()).isEqualTo(PASSWORD_HASH);
    }

    @Test
    @DisplayName("임시 비밀번호 계정은 바꾸기 전에는 다른 관리자 API가 403이고, 바꾼 뒤에는 된다")
    void temporaryPasswordUnblocks() throws Exception {
        MockHttpSession session = login(mockMvc, "test-temp");
        AdminLoginApiTest.expectPasswordChangeRequired(mockMvc.perform(get("/api/admin/categories").session(session)));
        change(session, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/categories").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/me").session(session))
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(false));
    }

    @Test
    @DisplayName("임시 비밀번호의 기간 안에 로그인한 세션은 기간이 지나도 끊기지 않고 비밀번호를 바꿀 수 있다. 바꾸면 DB의 기간 칸이 비워지고, 처음 기간이 지난 뒤에도 새 비밀번호로 로그인된다")
    void temporaryPasswordChangedAfterExpiry() throws Exception {
        // 시험용 임시 비밀번호 계정(9004)의 기간은 처음 시각부터 24시간이다(fixtures.sql). 끝나기 1분 전에 로그인하고 2분 뒤에
        // 쓴다 — 세션이 실제로 살아 있을 수 있는 간격(마지막 요청 뒤 30분 — 1.1)으로 기간의 끝을 넘긴다.
        clock.advance(Duration.ofHours(24).minusMinutes(1));
        MockHttpSession session = login(mockMvc, "test-temp");
        clock.advance(Duration.ofMinutes(2));
        mockMvc.perform(get("/api/admin/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passwordChangeRequired").value(true));

        change(session, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());
        assertThat(jdbcTemplate.queryForObject(
                        "select temporary_password_expires_at from admin_user where id = 9004", OffsetDateTime.class))
                .isNull();
        mockMvc.perform(loginRequest(mockMvc, "test-temp", NEW_PASSWORD)).andExpect(status().isOk());
        loginFails("test-temp", PASSWORD);
    }

    @Test
    @DisplayName("CSRF 머리글 없이 보낸 비밀번호 바꾸기는 403 FORBIDDEN이고 아무것도 바뀌지 않는다")
    void csrfRequired() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        passwordEncoder.reset();
        mockMvc.perform(put("/api/admin/me/password")
                        .session(session)
                        .cookie(csrfCookie(mockMvc))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body("wrong-password", NEW_PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        assertThat(passwordEncoder.allMatches.get()).isZero();
        assertThat(failedCount()).isZero();
        assertThat(passwordHash()).isEqualTo(PASSWORD_HASH);
    }

    @Test
    @DisplayName("틀린 횟수가 4일 때 틀린 로그인과 틀린 비밀번호 바꾸기를 동시에 보내도 실제 해시와 견주는 것은 한 번이고 잠긴다")
    void concurrentLoginAndChange() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        jdbcTemplate.update("update admin_user set failed_login_count = 4 where id = 9001");
        passwordEncoder.reset();
        Cookie csrf = csrfCookie(mockMvc);
        MockHttpServletRequestBuilder wrongLogin = withCsrf(
                post("/api/admin/login").param("username", "test-super").param("password", "wrong-password"), csrf);
        MockHttpServletRequestBuilder wrongChange = withCsrf(changeRequest(session, "wrong-password", NEW_PASSWORD), csrf);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<String> login = pool.submit(() -> {
                start.await();
                return mockMvc.perform(wrongLogin).andReturn().getResponse().getContentAsString();
            });
            Future<String> change = pool.submit(() -> {
                start.await();
                return mockMvc.perform(wrongChange).andReturn().getResponse().getContentAsString();
            });
            start.countDown();
            assertThat(login.get(10, TimeUnit.SECONDS)).contains("LOGIN_FAILED");
            assertThat(change.get(10, TimeUnit.SECONDS)).contains("ADMIN_CURRENT_PASSWORD_MISMATCH");
        } finally {
            pool.shutdownNow();
        }

        assertThat(passwordEncoder.realHashMatches.get()).isEqualTo(1);
        assertThat(failedCount()).isZero();
        assertThat(instant("locked_until")).isEqualTo(FixedClockConfig.NOW.plus(Duration.ofMinutes(10)));
    }

    @Test
    @DisplayName("계정 행을 기다리는 사이 다른 관리자가 비밀번호를 초기화(해시·기간·판 번호를 바꿈)하면, 차례가 와도 비밀번호를 보지 않고 401로 세션을 끝내며 틀린 횟수도 세지 않고 초기화한 기간도 그대로다")
    void resetWhileWaitingForRow() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        String resetHash = passwordEncoder.encode("temporary-pw-12");
        passwordEncoder.reset();
        String response = changeWhileRowHeld(session, other -> other.executeUpdate(
                "update admin_user set password_hash = '" + resetHash + "', password_change_required = true,"
                        + " temporary_password_expires_at = '2026-12-02 12:00:00+09',"
                        + " session_version = session_version + 1 where id = 9001"));
        assertThat(response).startsWith("401 ").contains("\"code\":\"UNAUTHORIZED\"");
        assertThat(passwordEncoder.allMatches.get()).as("비밀번호를 보지 않았다").isZero();
        assertThat(passwordHash()).isEqualTo(resetHash);
        assertThat(instant("temporary_password_expires_at")).isEqualTo(FixedClockConfig.NOW.plus(Duration.ofHours(24)));
        assertThat(failedCount()).as("방금 초기화한 계정에 틀린 횟수를 더하지 않는다").isZero();
        assertThat(session.isInvalid()).as("세션을 끝냈다").isTrue();
    }

    @Test
    @DisplayName("계정 행을 기다리는 사이 사용 중지되면, 차례가 와도 비밀번호를 바꾸지 않고 401로 세션을 끝낸다")
    void disabledWhileWaitingForRow() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        passwordEncoder.reset();
        String response = changeWhileRowHeld(session, other -> other.executeUpdate(
                "update admin_user set status = 'DISABLED', session_version = session_version + 1 where id = 9001"));
        assertThat(response).startsWith("401 ");
        assertThat(passwordEncoder.allMatches.get()).isZero();
        assertThat(passwordHash()).isEqualTo(PASSWORD_HASH);
        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    @DisplayName("같은 세션의 비밀번호 바꾸기 둘이 겹쳐 앞 요청이 먼저 바꾸면, 뒤 요청은 세션을 끝내지 않고 바뀐 비밀번호 기준으로 본다(지금 비밀번호 틀림)")
    void doubleSubmitInSameSession() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        String changedHash = passwordEncoder.encode(NEW_PASSWORD);
        // 앞 요청이 한 일을 그대로 한다: 행을 잡은 채 해시·판 번호를 바꾸고, 커밋하기 전에 세션에 새 판 번호를 저장한다.
        String response = changeWhileRowHeld(session, other -> {
            other.executeUpdate("update admin_user set password_hash = '" + changedHash + "',"
                    + " session_version = session_version + 1 where id = 9001");
            SecurityContext changed = SecurityContextHolder.createEmptyContext();
            changed.setAuthentication(
                    new LoginAdmin(9001L, "test-super", "시험 관리자", 1, FixedClockConfig.NOW).toAuthentication());
            session.setAttribute(SESSION_CONTEXT, changed);
        });
        assertThat(response).startsWith("400 ").contains("ADMIN_CURRENT_PASSWORD_MISMATCH");
        assertThat(session.isInvalid()).as("앞 요청이 바꾼 세션을 끝내지 않는다").isFalse();
        assertThat(failedCount()).isEqualTo(1);
        mockMvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("같은 세션의 다른 요청이 바꾸기 전 로그인 정보를 읽어 들고 있어도, 세션에 새 로그인 정보가 저장된 뒤면 세션을 끝내지 않고 통과한다. 새것이 저장되지 않은 세션은 끝낸다")
    void staleRequestInChangedSessionPasses() throws Exception {
        MockHttpSession changing = login(mockMvc, "test-super");
        MockHttpSession other = login(mockMvc, "test-super");
        SecurityContext before = (SecurityContext) changing.getAttribute(SESSION_CONTEXT);
        change(changing, PASSWORD, NEW_PASSWORD).andExpect(status().isOk());

        MockHttpSession readBeforeChange = new ReadBeforeChangeSession(changing, before);
        mockMvc.perform(get("/api/admin/categories").session(readBeforeChange)).andExpect(status().isOk());
        assertThat(readBeforeChange.isInvalid()).as("세션을 끝내지 않았다").isFalse();

        mockMvc.perform(get("/api/admin/categories").session(other)).andExpect(status().isUnauthorized());
        assertThat(other.isInvalid()).isTrue();
    }

    @Test
    @DisplayName("다른 트랜잭션이 계정 행을 잡고 있으면 비밀번호 바꾸기는 3초 뒤 409 ADMIN_USER_BUSY로 끝나고, 아무것도 바뀌지 않으며 세션은 그대로다")
    void lockWaitLimit() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        passwordEncoder.reset();
        MockHttpServletRequestBuilder request = withCsrf(mockMvc, changeRequest(session, PASSWORD, NEW_PASSWORD));
        ExecutorService pool = Executors.newSingleThreadExecutor();
        long elapsed;
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            try {
                statement.execute("select id from admin_user where id = 9001 for update");
                long started = System.nanoTime();
                // 상한이 듣지 않으면 끝없이 기다리므로, 시험 쪽에서 8초까지만 기다린다.
                Future<?> result = pool.submit(() -> {
                    mockMvc.perform(request)
                            .andExpect(status().isConflict())
                            .andExpect(jsonPath("$.error.code").value("ADMIN_USER_BUSY"));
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
        assertThat(passwordEncoder.allMatches.get()).isZero();
        assertThat(passwordHash()).isEqualTo(PASSWORD_HASH);
        assertThat(column("session_version", Integer.class)).isZero();
        mockMvc.perform(get("/api/admin/me").session(session)).andExpect(status().isOk());
    }

    /** CSRF 값을 붙여 이 세션으로 비밀번호 바꾸기를 보낸다. */
    ResultActions change(MockHttpSession session, String currentPassword, String newPassword) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, changeRequest(session, currentPassword, newPassword)));
    }

    /** CSRF 값을 붙이기 전의 비밀번호 바꾸기 요청. */
    MockHttpServletRequestBuilder changeRequest(MockHttpSession session, String currentPassword, String newPassword) {
        return put("/api/admin/me/password")
                .session(session)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(currentPassword, newPassword));
    }

    /** 요청 본문 JSON. */
    String body(String currentPassword, String newPassword) {
        return jsonMapper.writeValueAsString(Map.of("currentPassword", currentPassword, "newPassword", newPassword));
    }

    /** 행을 잡은 다른 연결에서 할 일. */
    interface WhileHeld {

        /** 다른 연결의 문장으로 할 일을 한다. 커밋은 부르는 쪽이 한다. */
        void run(Statement other) throws Exception;
    }

    /**
     * 다른 연결이 계정 행을 잡은 채 이 세션으로 비밀번호 바꾸기(지금 비밀번호는 맞음)를 보내고, 그 요청이 행을 기다리기 시작하면 할 일을
     * 하고 커밋한다. 응답을 「상태 본문」으로 돌려준다.
     */
    String changeWhileRowHeld(MockHttpSession session, WhileHeld whileHeld) throws Exception {
        MockHttpServletRequestBuilder request = withCsrf(mockMvc, changeRequest(session, PASSWORD, NEW_PASSWORD));
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            Future<String> result;
            try {
                statement.execute("select id from admin_user where id = 9001 for update");
                result = pool.submit(() -> {
                    var response = mockMvc.perform(request).andReturn().getResponse();
                    return response.getStatus() + " " + response.getContentAsString();
                });
                waitUntilSomeoneWaitsForRowLock();
                whileHeld.run(statement);
                other.commit();
            } catch (Exception e) {
                other.rollback();
                throw e;
            }
            return result.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
    }

    /** 다른 연결이 행 잠금을 기다리기 시작할 때까지 기다린다(2초까지). */
    void waitUntilSomeoneWaitsForRowLock() throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbcTemplate.queryForObject(
                    "select count(*) from pg_stat_activity where wait_event_type = 'Lock' and datname = current_database()",
                    Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("비밀번호 바꾸기가 계정 행 잠금을 기다리지 않았다");
    }

    /** 로그인이 401 LOGIN_FAILED로 끝나는지 본다. */
    void loginFails(String loginId, String password) throws Exception {
        mockMvc.perform(loginRequest(mockMvc, loginId, password))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"));
    }

    /** 400 ADMIN_CURRENT_PASSWORD_MISMATCH 인지 본다. */
    static void currentPasswordMismatch(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("ADMIN_CURRENT_PASSWORD_MISMATCH"));
    }

    /** 400 INVALID_INPUT 이고 이 칸에 이 이유가 붙었는지 본다. */
    static void invalidField(ResultActions result, String field, String reason) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field))
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value(reason));
    }

    /** 시험용 관리자 9001의 틀린 횟수. */
    int failedCount() {
        return column("failed_login_count", Integer.class);
    }

    /** 시험용 관리자 9001의 비밀번호 해시. */
    String passwordHash() {
        return column("password_hash", String.class);
    }

    /** 시험용 관리자 9001의 일시 칸. 비었으면 null. */
    Instant instant(String name) {
        OffsetDateTime value = column(name, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    /** 시험용 관리자 9001의 칸 하나. */
    <T> T column(String name, Class<T> type) {
        return jdbcTemplate.queryForObject("select " + name + " from admin_user where id = 9001", type);
    }

    /**
     * 로그인 정보를 처음 한 번만 바꾸기 전 것으로 돌려주는 세션. 요청이 시작할 때 로그인 정보를 읽은 뒤, 같은 세션의 비밀번호 바꾸기가
     * 새것을 저장한 상황을 만든다 — 세션 확인 필터가 끝내기 직전에 다시 읽으면 새것이 나온다.
     */
    static class ReadBeforeChangeSession extends MockHttpSession {

        private final SecurityContext before;
        private boolean served;

        /** 원래 세션의 값을 옮겨 담는다. */
        ReadBeforeChangeSession(MockHttpSession source, SecurityContext before) {
            this.before = before;
            for (String name : Collections.list(source.getAttributeNames())) {
                setAttribute(name, source.getAttribute(name));
            }
        }

        /** 로그인 정보는 처음 한 번만 바꾸기 전 것을 준다. */
        @Override
        public synchronized Object getAttribute(String name) {
            if (SESSION_CONTEXT.equals(name) && !served) {
                served = true;
                return before;
            }
            return super.getAttribute(name);
        }
    }
}
