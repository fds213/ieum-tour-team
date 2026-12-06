package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.PASSWORD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;

import com.ieumtour.support.TestcontainersConfig;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.StringJoiner;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import tools.jackson.databind.json.JsonMapper;

/**
 * 비밀번호를 바꾸면 세션 번호(JSESSIONID)도 새로 바꾼다(docs/api/member.md 1.5·1.7, 이슈 #82). 내장 서버를 실제로 띄우고 HTTP로
 * 부른다 — MockMvc는 세션 객체를 직접 넘겨 쿠키가 바뀌는 것을 보지 못한다. 쿠키는 브라우저처럼 저절로 주고받지 않고 직접 들고 다닌다
 * (옛 번호로 보내는 요청을 만들려고).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminPasswordSessionIdTest {

    static final String NEW_PASSWORD = "new-password-2026";

    static final String NEXT_PASSWORD = "next-password-2027";

    static final String SESSION_COOKIE = "JSESSIONID";

    static final String CSRF_COOKIE = "XSRF-TOKEN";

    final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    final ExecutorService pool = Executors.newSingleThreadExecutor();

    @LocalServerPort
    int port;

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    JsonMapper jsonMapper;

    /** 시험마다 겹친 요청을 보내던 스레드를 멈춘다. */
    @AfterEach
    void stopPool() {
        pool.shutdownNow();
    }

    @Test
    @DisplayName("비밀번호를 바꾸면 응답이 새 JSESSIONID를 주고 XSRF-TOKEN 쿠키는 그대로다. 바꿀 때마다 바로 옛 번호로 새로 보낸 요청은 GET 401·쓰기 401(CSRF 맞음)·403(CSRF 머리글 없음)이고 같은 관리자의 다른 세션은 401이며, 새 번호로는 GET 없이 바로 보낸 쓰기 요청(또 바꾸기)과 GET이 통과한다")
    void changeGivesNewSessionId() throws Exception {
        Cookies changing = login("test-super", PASSWORD);
        Cookies other = login("test-super", PASSWORD);
        assertThat(get("/api/admin/me", other).status()).isEqualTo(200);

        Reply changed = changePassword(changing, PASSWORD, NEW_PASSWORD);
        assertThat(changed.status()).isEqualTo(200);
        String newId = changed.cookies().get(SESSION_COOKIE);
        assertThat(newId).isNotBlank().isNotEqualTo(changing.sessionId());
        assertThat(changed.cookies()).doesNotContainKey(CSRF_COOKIE);
        expectOldIdRejected(changing);
        expectError(get("/api/admin/me", other), 401, "UNAUTHORIZED");

        Cookies renewed = changing.withSessionId(newId);
        Reply changedAgain = changePassword(renewed, NEW_PASSWORD, NEXT_PASSWORD);
        assertThat(changedAgain.status()).as("GET 없이 새 번호로 바로 보낸 쓰기 요청").isEqualTo(200);
        String nextId = changedAgain.cookies().get(SESSION_COOKIE);
        assertThat(nextId).isNotBlank().isNotEqualTo(newId);
        expectOldIdRejected(renewed);
        assertThat(get("/api/admin/categories", changing.withSessionId(nextId)).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("비밀번호 바꾸기가 실패하면(지금 비밀번호 틀림·새 비밀번호 규칙·409 ADMIN_USER_BUSY) 새 세션 번호를 주지 않고 원래 번호로 계속 쓴다")
    void failureKeepsSessionId() throws Exception {
        Cookies session = login("test-super", PASSWORD);

        Reply mismatch = changePassword(session, "wrong-password", NEW_PASSWORD);
        expectError(mismatch, 400, "ADMIN_CURRENT_PASSWORD_MISMATCH");
        assertThat(mismatch.cookies()).doesNotContainKey(SESSION_COOKIE);

        Reply invalid = changePassword(session, PASSWORD, "short-pw1");
        expectError(invalid, 400, "INVALID_INPUT");
        assertThat(invalid.cookies()).doesNotContainKey(SESSION_COOKIE);

        Reply busy;
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            try {
                statement.execute("select id from admin_user where id = 9001 for update");
                busy = changePassword(session, PASSWORD, NEW_PASSWORD);
            } finally {
                other.rollback();
            }
        }
        expectError(busy, 409, "ADMIN_USER_BUSY");
        assertThat(busy.cookies()).doesNotContainKey(SESSION_COOKIE);

        assertThat(get("/api/admin/me", session).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("비밀번호를 바꾸는 사이 같은 세션의 로그아웃이 세션을 끝냈으면, 바꾸기는 500이 아니라 200(비밀번호는 바뀜)이고 새 세션 번호를 주지 않는다. 옛 번호는 401로 되살아나지 않고, 새 비밀번호로 로그인된다")
    void logoutWhileChanging() throws Exception {
        Cookies session = login("test-super", PASSWORD);
        Reply changed;
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            Future<Reply> change;
            try {
                statement.execute("select id from admin_user where id = 9001 for update");
                change = pool.submit(() -> changePassword(session, PASSWORD, NEW_PASSWORD));
                waitUntilSomeoneWaitsForLock();
                assertThat(send("POST", "/api/admin/logout", session, true, null).status()).isEqualTo(200);
            } finally {
                other.rollback();
            }
            changed = change.get(10, TimeUnit.SECONDS);
        }
        assertThat(changed.status()).isEqualTo(200);
        assertThat(changed.cookies()).doesNotContainKey(SESSION_COOKIE);

        expectError(get("/api/admin/me", session), 401, "UNAUTHORIZED");
        expectError(loginReply("test-super", PASSWORD), 401, "LOGIN_FAILED");
        assertThat(loginReply("test-super", NEW_PASSWORD).status()).isEqualTo(200);
    }

    @Test
    @DisplayName("옛 번호로 이미 세션을 찾아 처리 중이던 요청은 그 사이 비밀번호를 바꿔 번호가 바뀌어도 그대로 끝난다(200). 바뀐 뒤 옛 번호로 새로 보낸 요청은 401이다")
    void requestInProgressFinishes() throws Exception {
        Cookies session = login("test-super", PASSWORD);
        Reply inProgress;
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            other.setAutoCommit(false);
            Future<Reply> categories;
            try {
                // 세션 확인을 지난 요청이 상품 분류 표를 읽다가 멈추게 한다.
                statement.execute("lock table category in access exclusive mode");
                categories = pool.submit(() -> get("/api/admin/categories", session));
                waitUntilSomeoneWaitsForLock();

                Reply changed = changePassword(session, PASSWORD, NEW_PASSWORD);
                assertThat(changed.status()).isEqualTo(200);
                assertThat(changed.cookies().get(SESSION_COOKIE)).isNotBlank().isNotEqualTo(session.sessionId());
                expectError(get("/api/admin/me", session), 401, "UNAUTHORIZED");
            } finally {
                other.rollback();
            }
            inProgress = categories.get(10, TimeUnit.SECONDS);
        }
        assertThat(inProgress.status()).isEqualTo(200);
    }

    @Test
    @DisplayName("[받아들인 한계] 비밀번호를 바꾼 뒤 옛 번호로 온 로그아웃은 세션을 찾지 못해도 200이고, 새 번호의 세션은 끝나지 않는다")
    void logoutWithOldIdAfterChange() throws Exception {
        Cookies session = login("test-super", PASSWORD);
        Reply changed = changePassword(session, PASSWORD, NEW_PASSWORD);
        Cookies renewed = session.withSessionId(changed.cookies().get(SESSION_COOKIE));

        assertThat(send("POST", "/api/admin/logout", session, true, null).status()).isEqualTo(200);
        assertThat(get("/api/admin/me", renewed).status()).isEqualTo(200);
    }

    /** 브라우저 하나가 들고 있는 쿠키 — 세션 번호와 CSRF 값. */
    record Cookies(String sessionId, String csrf) {

        /** 세션 번호만 바꾼 쿠키. */
        Cookies withSessionId(String sessionId) {
            return new Cookies(sessionId, csrf);
        }
    }

    /** 응답의 상태·본문과 응답이 준 쿠키(이름 → 값. 지우기만 한 쿠키는 빈 값). */
    record Reply(int status, String body, Map<String, String> cookies) {}

    /** 화면처럼 XSRF-TOKEN 쿠키를 받은 뒤 로그인하고, 로그인 응답이 준 세션 번호와 새 CSRF 값을 돌려준다. */
    Cookies login(String loginId, String password) throws Exception {
        Reply reply = loginReply(loginId, password);
        assertThat(reply.status()).isEqualTo(200);
        assertThat(reply.cookies().get(SESSION_COOKIE)).isNotBlank();
        assertThat(reply.cookies().get(CSRF_COOKIE)).isNotBlank();
        return new Cookies(reply.cookies().get(SESSION_COOKIE), reply.cookies().get(CSRF_COOKIE));
    }

    /** XSRF-TOKEN 쿠키를 받은 뒤 로그인 요청(폼 값)을 보낸다. */
    Reply loginReply(String loginId, String password) throws Exception {
        String csrf = get("/api/ping", new Cookies(null, null)).cookies().get(CSRF_COOKIE);
        assertThat(csrf).isNotBlank();
        String form = "username=" + URLEncoder.encode(loginId, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
        HttpRequest.Builder request = request("/api/admin/login", new Cookies(null, csrf), true)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(BodyPublishers.ofString(form));
        return reply(request);
    }

    /** GET 요청. */
    Reply get(String path, Cookies cookies) throws Exception {
        return reply(request(path, cookies, false).GET());
    }

    /** CSRF 머리글을 붙여 비밀번호 바꾸기를 보낸다. */
    Reply changePassword(Cookies cookies, String currentPassword, String newPassword) throws Exception {
        return send("PUT", "/api/admin/me/password", cookies, true, passwordBody(currentPassword, newPassword));
    }

    /** 비밀번호 바꾸기 본문 JSON. */
    String passwordBody(String currentPassword, String newPassword) {
        return jsonMapper.writeValueAsString(Map.of("currentPassword", currentPassword, "newPassword", newPassword));
    }

    /** GET이 아닌 요청. {@code json}이 있으면 JSON 본문으로 보낸다. */
    Reply send(String method, String path, Cookies cookies, boolean csrfHeader, String json) throws Exception {
        HttpRequest.Builder request = request(path, cookies, csrfHeader);
        if (json == null) {
            request.method(method, BodyPublishers.noBody());
        } else {
            request.header("Content-Type", "application/json").method(method, BodyPublishers.ofString(json));
        }
        return reply(request);
    }

    /** 이 쿠키를 싣고(값이 있는 것만), {@code csrfHeader}면 CSRF 값을 X-XSRF-TOKEN 머리글에도 넣은 요청. */
    HttpRequest.Builder request(String path, Cookies cookies, boolean csrfHeader) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json");
        StringJoiner cookie = new StringJoiner("; ");
        if (cookies.sessionId() != null) {
            cookie.add(SESSION_COOKIE + "=" + cookies.sessionId());
        }
        if (cookies.csrf() != null) {
            cookie.add(CSRF_COOKIE + "=" + cookies.csrf());
        }
        if (cookie.length() > 0) {
            request.header("Cookie", cookie.toString());
        }
        if (csrfHeader && cookies.csrf() != null) {
            request.header("X-XSRF-TOKEN", cookies.csrf());
        }
        return request;
    }

    /** 요청을 보내고 상태·본문·응답이 준 쿠키를 모은다. 같은 이름을 지운 뒤 새로 주면 새 값을 남긴다. */
    Reply reply(HttpRequest.Builder request) throws Exception {
        HttpResponse<String> response = http.send(request.build(), BodyHandlers.ofString(StandardCharsets.UTF_8));
        Map<String, String> cookies = new LinkedHashMap<>();
        for (String header : response.headers().allValues("Set-Cookie")) {
            String pair = header.split(";", 2)[0];
            int equals = pair.indexOf('=');
            String name = pair.substring(0, equals).trim();
            String value = pair.substring(equals + 1).trim();
            boolean removed = value.isEmpty() || header.toLowerCase(Locale.ROOT).contains("max-age=0");
            if (removed) {
                cookies.putIfAbsent(name, "");
            } else {
                cookies.put(name, value);
            }
        }
        return new Reply(response.statusCode(), response.body(), cookies);
    }

    /** 바뀌기 전 번호로 새로 보낸 요청이 GET 401·쓰기 401(CSRF 맞음)·403(CSRF 머리글 없음)인지 본다. 비밀번호는 바뀌지 않는다. */
    void expectOldIdRejected(Cookies old) throws Exception {
        expectError(get("/api/admin/me", old), 401, "UNAUTHORIZED");
        expectError(changePassword(old, NEW_PASSWORD, NEXT_PASSWORD), 401, "UNAUTHORIZED");
        expectError(send("PUT", "/api/admin/me/password", old, false, passwordBody(NEW_PASSWORD, NEXT_PASSWORD)),
                403, "FORBIDDEN");
    }

    /** 이 상태와 오류 코드인지 본다. */
    static void expectError(Reply reply, int status, String code) {
        assertThat(reply.status()).as(reply.body()).isEqualTo(status);
        assertThat(reply.body()).contains("\"code\":\"" + code + "\"");
    }

    /** 다른 연결이 잡은 잠금을 어느 요청이 기다리기 시작할 때까지 기다린다(2초까지). */
    void waitUntilSomeoneWaitsForLock() throws InterruptedException {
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
        throw new AssertionError("요청이 잠금을 기다리지 않았다");
    }
}
