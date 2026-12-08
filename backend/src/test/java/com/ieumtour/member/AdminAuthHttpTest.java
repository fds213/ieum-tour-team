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
 * 관리자 로그인을 내장 서버에 실제 HTTP로 보내 보는 시험(docs/api/member.md 1.1, 이슈 #169). MockMvc는 서블릿 컨테이너(Tomcat)를
 * 거치지 않아 보지 못하는 둘을 본다: 세션 쿠키(JSESSIONID)·CSRF 쿠키(XSRF-TOKEN)의 속성(Secure·SameSite·HttpOnly)과 로그인·로그아웃
 * 때 쿠키가 바뀌는 것, 그리고 Tomcat이 주소를 고친 뒤에도 관리자 주소가 막히는 것. 쿠키는 브라우저처럼 저절로 주고받지 않고 직접
 * 들고 다닌다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class AdminAuthHttpTest {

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
        String session = lastSetCookie(login, SESSION_COOKIE).orElseThrow();
        assertThat(attribute(session, "HttpOnly")).as(session).isPresent();
        assertThat(attribute(session, "SameSite")).as(session).contains("Lax");
        String csrfAfter = lastSetCookie(login, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(csrfAfter, "SameSite")).as(csrfAfter).contains("Lax");
        assertThat(value(csrfAfter)).isNotEqualTo(value(csrfBefore));
    }

    @Test
    @DisplayName("HTTPS를 받는 앞단이 X-Forwarded-Proto: https로 넘긴 로그인이면 세션 쿠키와 CSRF 쿠키에 Secure가 붙는다")
    void cookiesAreSecureBehindHttpsProxy() throws Exception {
        String firstCsrf = lastSetCookie(get("/api/ping", null, null, true), CSRF_COOKIE).orElseThrow();
        assertThat(attribute(firstCsrf, "Secure")).as(firstCsrf).isPresent();
        HttpResponse<String> login = login(value(firstCsrf), true);
        assertThat(login.statusCode()).isEqualTo(200);
        String session = lastSetCookie(login, SESSION_COOKIE).orElseThrow();
        String csrfCookie = lastSetCookie(login, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(session, "Secure")).as(session).isPresent();
        assertThat(attribute(csrfCookie, "Secure")).as(csrfCookie).isPresent();
        assertThat(get("/api/admin/me", value(session), null, true).statusCode())
                .as("브라우저에 남는 세션 쿠키로 로그인이 이어진다").isEqualTo(200);

        HttpResponse<String> logout = post("/api/admin/logout", value(session), value(csrfCookie), null, true);
        assertThat(logout.statusCode()).isEqualTo(200);
        assertThat(allSetCookies(logout, SESSION_COOKIE)).isNotEmpty().allMatch(AdminAuthHttpTest::isDeletion);
        String csrfAfterLogout = lastSetCookie(logout, CSRF_COOKIE).orElseThrow();
        assertThat(attribute(csrfAfterLogout, "Secure")).as(csrfAfterLogout).isPresent();
        assertThat(attribute(csrfAfterLogout, "SameSite")).as(csrfAfterLogout).contains("Lax");
    }

    @Test
    @DisplayName("앞단 머리글 없이 http로 온 로그인(로컬 개발)에는 두 쿠키 모두 Secure가 붙지 않는다 — 붙으면 http 화면에서 로그인이 이어지지 않는다")
    void cookiesAreNotSecureOverPlainHttp() throws Exception {
        String csrf = cookieValue(get("/api/ping", null, null, false), CSRF_COOKIE).orElseThrow();
        HttpResponse<String> login = login(csrf, false);
        assertThat(login.statusCode()).isEqualTo(200);
        String session = lastSetCookie(login, SESSION_COOKIE).orElseThrow();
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
        List<String> sessionCookies = allSetCookies(logout, SESSION_COOKIE);
        assertThat(sessionCookies).as("세션 쿠키를 지우기만 하고 새로 주지 않는다").isNotEmpty().allMatch(AdminAuthHttpTest::isDeletion);
        assertThat(attribute(sessionCookies.getLast(), "Path")).contains("/");
        assertThat(cookieValue(logout, CSRF_COOKIE)).isPresent().get().isNotEqualTo(csrfAfterLogin);
        assertThat(get("/api/admin/me", session, csrfAfterLogin, false).statusCode()).isEqualTo(401);
    }

    @Test
    @DisplayName("세션이 없는 로그아웃도 성공으로 답하고 세션 쿠키를 지운다")
    void logoutWithoutSessionDeletesCookie() throws Exception {
        String csrf = cookieValue(get("/api/ping", null, null, false), CSRF_COOKIE).orElseThrow();
        HttpResponse<String> logout = post("/api/admin/logout", "no-such-session", csrf, null, false);
        assertThat(logout.statusCode()).isEqualTo(200);
        assertThat(allSetCookies(logout, SESSION_COOKIE)).isNotEmpty().allMatch(AdminAuthHttpTest::isDeletion);
    }

    @Test
    @DisplayName("주소를 비틀어(끝의 /·대문자·//·..·;·%2e·%2F) 관리자 API를 로그인 없이 불러도 Tomcat이 고친 주소까지 막혀 400·401·403·404 가운데 하나다")
    void pathTricksDoNotBypass() throws Exception {
        String csrf = cookieValue(get("/api/ping", null, null, false), CSRF_COOKIE).orElseThrow();
        HttpResponse<String> login = login(csrf, false);
        String session = cookieValue(login, SESSION_COOKIE).orElseThrow();
        assertThat(get("/api/admin/products", session, null, false).statusCode())
                .as("기준 주소는 로그인하면 열린다 — 아니면 아래 결과가 아무것도 말하지 않는다").isEqualTo(200);
        assertThat(get("/api/admin/products", null, null, false).statusCode()).isEqualTo(401);
        for (String path : List.of("/api/admin/products/", "/API/ADMIN/products", "/api/Admin/products",
                "/api//admin/products", "/api/x/../admin/products", "/api/admin;x=1/products",
                "/api/admin/%2e%2e/admin/products", "/api%2Fadmin/products")) {
            assertThat(get(path, null, null, false).statusCode()).as(path).isIn(400, 401, 403, 404);
        }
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

    /** 이 이름의 Set-Cookie 머리글 전체를 온 차례대로. */
    static List<String> allSetCookies(HttpResponse<String> response, String name) {
        return response.headers().allValues("Set-Cookie").stream().filter(h -> h.startsWith(name + "=")).toList();
    }

    /**
     * 이 이름의 마지막 Set-Cookie 머리글 — 브라우저에 남는 것. 마지막이 지우는 쿠키면 빈 값이다(앞서 준 새 값도 브라우저에서 지워진다).
     * 지우는 쿠키 뒤에 새 쿠키가 오면 새 것이다(로그인·로그아웃의 CSRF 쿠키).
     */
    static Optional<String> lastSetCookie(HttpResponse<String> response, String name) {
        List<String> all = allSetCookies(response, name);
        return all.isEmpty() || isDeletion(all.getLast()) ? Optional.empty() : Optional.of(all.getLast());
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
        return lastSetCookie(response, name).map(AdminAuthHttpTest::value);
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
