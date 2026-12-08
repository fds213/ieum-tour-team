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
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.StringJoiner;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;

/**
 * 세션 쿠키(JSESSIONID)·CSRF 쿠키(XSRF-TOKEN)의 속성과 로그인·로그아웃 때 쿠키가 어떻게 바뀌는지(docs/api/member.md 1.1, 이슈 #169).
 * 내장 서버를 띄워 실제 HTTP로 부른다 — MockMvc는 서블릿 컨테이너가 붙이는 쿠키 속성(Secure·SameSite·HttpOnly)을 보지 못한다.
 * 쿠키는 브라우저처럼 저절로 주고받지 않고 직접 들고 다닌다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminSessionCookieTest {

    static final String SESSION_COOKIE = "JSESSIONID";

    static final String CSRF_COOKIE = "XSRF-TOKEN";

    final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    @LocalServerPort
    int port;

    @Test
    @DisplayName("로그인하면 세션 쿠키는 HttpOnly·SameSite=Lax이고, CSRF 쿠키도 SameSite=Lax인 새 값을 준다")
    void loginCookieAttributes() throws Exception {
        HttpResponse<String> ping = get("/api/ping", null, null, false);
        String csrfBefore = lastSetCookie(ping, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(csrfBefore, "SameSite")).as(csrfBefore).contains("Lax");

        HttpResponse<String> login = login(value(csrfBefore), false);
        assertThat(login.statusCode()).isEqualTo(200);
        String session = setCookie(login, SESSION_COOKIE).orElseThrow();
        assertThat(attribute(session, "HttpOnly")).as(session).isPresent();
        assertThat(attribute(session, "SameSite")).as(session).contains("Lax");
        String csrfAfter = lastSetCookie(login, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(csrfAfter, "SameSite")).as(csrfAfter).contains("Lax");
        assertThat(value(csrfAfter)).isNotEqualTo(value(csrfBefore));
    }

    @Test
    @DisplayName("HTTPS를 받는 앞단이 X-Forwarded-Proto: https로 넘긴 로그인이면 세션 쿠키와 CSRF 쿠키에 Secure가 붙는다")
    void cookiesAreSecureBehindHttpsProxy() throws Exception {
        String csrf = cookieValue(get("/api/ping", null, null, true), CSRF_COOKIE).orElseThrow();
        HttpResponse<String> login = login(csrf, true);
        assertThat(login.statusCode()).isEqualTo(200);
        String session = setCookie(login, SESSION_COOKIE).orElseThrow();
        String csrfCookie = lastSetCookie(login, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(session, "Secure")).as(session).isPresent();
        assertThat(attribute(csrfCookie, "Secure")).as(csrfCookie).isPresent();
    }

    @Test
    @DisplayName("앞단 머리글 없이 http로 온 로그인(로컬 개발)에는 두 쿠키 모두 Secure가 붙지 않는다 — 붙으면 http 화면에서 로그인이 이어지지 않는다")
    void cookiesAreNotSecureOverPlainHttp() throws Exception {
        String csrf = cookieValue(get("/api/ping", null, null, false), CSRF_COOKIE).orElseThrow();
        HttpResponse<String> login = login(csrf, false);
        assertThat(login.statusCode()).isEqualTo(200);
        String session = setCookie(login, SESSION_COOKIE).orElseThrow();
        String csrfCookie = lastSetCookie(login, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(session, "Secure")).as(session).isEmpty();
        assertThat(attribute(csrfCookie, "Secure")).as(csrfCookie).isEmpty();
    }

    @Test
    @DisplayName("로그아웃하면 서버 세션이 끝나 옛 세션 쿠키로 부른 관리자 API는 401이고, 응답이 세션 쿠키를 지우며 새 CSRF 값을 준다")
    void logoutEndsSessionAndDeletesCookie() throws Exception {
        String csrf = cookieValue(get("/api/ping", null, null, false), CSRF_COOKIE).orElseThrow();
        HttpResponse<String> login = login(csrf, false);
        String session = cookieValue(login, SESSION_COOKIE).orElseThrow();
        String csrfAfterLogin = cookieValue(login, CSRF_COOKIE).orElseThrow();
        assertThat(get("/api/admin/me", session, csrfAfterLogin, false).statusCode()).isEqualTo(200);

        HttpResponse<String> logout = post("/api/admin/logout", session, csrfAfterLogin, null, false);
        assertThat(logout.statusCode()).isEqualTo(200);
        String deleted = setCookie(logout, SESSION_COOKIE).orElse("(JSESSIONID Set-Cookie 없음)");
        assertThat(isDeletion(deleted)).as(deleted).isTrue();
        assertThat(attribute(deleted, "Path")).as(deleted).contains("/");
        assertThat(cookieValue(logout, CSRF_COOKIE)).isPresent().get().isNotEqualTo(csrfAfterLogin);
        assertThat(get("/api/admin/me", session, csrfAfterLogin, false).statusCode()).isEqualTo(401);
    }

    // ── 도구 ──────────────────────────────────────────────────────

    /** CSRF 값을 붙여 test-super로 로그인한다. {@code https}면 앞단이 HTTPS로 받은 것처럼 X-Forwarded-Proto를 붙인다. */
    HttpResponse<String> login(String csrf, boolean https) throws Exception {
        String form = "username=" + URLEncoder.encode("test-super", StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(PASSWORD, StandardCharsets.UTF_8);
        return post("/api/admin/login", null, csrf, form, https);
    }

    /** 이 쿠키들을 실어 GET을 보낸다. */
    HttpResponse<String> get(String path, String session, String csrf, boolean https) throws Exception {
        return http.send(request(path, session, csrf, false, https).GET().build(), BodyHandlers.ofString());
    }

    /** 이 쿠키들과 CSRF 머리글을 실어 POST를 보낸다. {@code form}이 있으면 폼 값으로 보낸다. */
    HttpResponse<String> post(String path, String session, String csrf, String form, boolean https) throws Exception {
        HttpRequest.Builder request = request(path, session, csrf, true, https);
        if (form != null) {
            request.header("Content-Type", "application/x-www-form-urlencoded");
        }
        request.POST(form == null ? BodyPublishers.noBody() : BodyPublishers.ofString(form));
        return http.send(request.build(), BodyHandlers.ofString());
    }

    /** 요청의 주소·쿠키·머리글을 채운다. */
    HttpRequest.Builder request(String path, String session, String csrf, boolean csrfHeader, boolean https) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("Accept", "application/json");
        StringJoiner cookie = new StringJoiner("; ");
        if (session != null) {
            cookie.add(SESSION_COOKIE + "=" + session);
        }
        if (csrf != null) {
            cookie.add(CSRF_COOKIE + "=" + csrf);
        }
        if (cookie.length() > 0) {
            request.header("Cookie", cookie.toString());
        }
        if (csrfHeader && csrf != null) {
            request.header("X-XSRF-TOKEN", csrf);
        }
        if (https) {
            request.header("X-Forwarded-Proto", "https");
        }
        return request;
    }

    /** 이 이름의 첫 Set-Cookie 머리글 전체. */
    static Optional<String> setCookie(HttpResponse<String> response, String name) {
        return response.headers().allValues("Set-Cookie").stream().filter(h -> h.startsWith(name + "=")).findFirst();
    }

    /** 이 이름의 마지막 Set-Cookie 머리글 전체 가운데 지우는 쿠키가 아닌 것(지우는 쿠키 뒤에 새 쿠키가 오면 새 것). */
    static Optional<String> lastSetCookie(HttpResponse<String> response, String name) {
        List<String> all = response.headers().allValues("Set-Cookie").stream()
                .filter(h -> h.startsWith(name + "=") && !isDeletion(h))
                .toList();
        return all.isEmpty() ? Optional.empty() : Optional.of(all.getLast());
    }

    /**
     * 브라우저에게 이 쿠키를 지우라는 Set-Cookie인가 — 값이 비었고, {@code Max-Age=0}이거나 {@code Expires}가 지난 시각이다. 내장
     * Tomcat은 세션 쿠키를 지울 때 {@code Max-Age} 없이 1970년 {@code Expires}만 쓴다.
     */
    static boolean isDeletion(String setCookie) {
        if (!value(setCookie).isEmpty()) {
            return false;
        }
        if (attribute(setCookie, "Max-Age").filter("0"::equals).isPresent()) {
            return true;
        }
        return attribute(setCookie, "Expires")
                .map(expires -> ZonedDateTime.parse(expires, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant())
                .filter(expires -> expires.isBefore(Instant.now()))
                .isPresent();
    }

    /** 이 이름의 마지막(지우지 않은) 쿠키 값. */
    static Optional<String> cookieValue(HttpResponse<String> response, String name) {
        return lastSetCookie(response, name).map(AdminSessionCookieTest::value);
    }

    /** Set-Cookie 머리글의 쿠키 값(첫 칸의 = 뒤). */
    static String value(String setCookie) {
        String first = setCookie.split(";", 2)[0];
        return first.substring(first.indexOf('=') + 1);
    }

    /**
     * Set-Cookie 머리글에서 이 속성(대소문자 가리지 않음)의 값. 값 없는 속성(HttpOnly·Secure)은 빈 글자, 속성이 없으면 빈 값.
     * 글자가 들어 있는지로 보지 않고 칸을 나눠 본다 — 「SameSite」 안의 글자를 「Secure」로 잘못 읽지 않게.
     */
    static Optional<String> attribute(String setCookie, String name) {
        return Arrays.stream(setCookie.split(";"))
                .skip(1)
                .map(String::trim)
                .filter(part -> part.toLowerCase(Locale.ROOT).equals(name.toLowerCase(Locale.ROOT))
                        || part.toLowerCase(Locale.ROOT).startsWith(name.toLowerCase(Locale.ROOT) + "="))
                .map(part -> part.contains("=") ? part.substring(part.indexOf('=') + 1).trim() : "")
                .findFirst();
    }
}
