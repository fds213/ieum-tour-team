package com.ieumtour.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * MockMvc 로 화면처럼 실제 로그인을 한다(이슈 #47 6) — 로그인과 세션 자체를 보는 시험에 쓴다. 로그인 과정이 상관없는 관리자 API
 * 시험은 {@link WithLoginAdmin}을 쓴다.
 *
 * <p>시험 도구의 {@code csrf()}는 쓰지 않는다 — 한 번 쓰면 같은 시험 문맥의 CSRF 저장소를 바꿔 다른 시험에 영향을 준다.
 */
public final class AdminLogin {

    /** 시험용 관리자(src/test/resources/member/fixtures.sql)의 비밀번호. */
    public static final String PASSWORD = "test-password";

    /** fixtures.sql 의 비밀번호 해시. */
    public static final String PASSWORD_HASH = "$2a$10$7t.2e8kUo/zP1mgjSEmmAODUwuy5KzCE3ReWJCsns7hcezbuPTmLO";

    private AdminLogin() {}

    /** 화면처럼 GET 응답으로 XSRF-TOKEN 쿠키를 받는다. */
    public static Cookie csrfCookie(MockMvc mockMvc) throws Exception {
        return mockMvc.perform(get("/api/ping")).andReturn().getResponse().getCookie("XSRF-TOKEN");
    }

    /** 받은 쿠키를 돌려보내고 같은 값을 X-XSRF-TOKEN 머리글에 넣는다. */
    public static MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request, Cookie token) {
        return request.cookie(token).header("X-XSRF-TOKEN", token.getValue());
    }

    /** 새 CSRF 값을 받아 붙인다. */
    public static MockHttpServletRequestBuilder withCsrf(MockMvc mockMvc, MockHttpServletRequestBuilder request)
            throws Exception {
        return withCsrf(request, csrfCookie(mockMvc));
    }

    /** CSRF 값을 붙인 로그인 요청(폼 값). */
    public static MockHttpServletRequestBuilder loginRequest(MockMvc mockMvc, String loginId, String password)
            throws Exception {
        return withCsrf(mockMvc, post("/api/admin/login").param("username", loginId).param("password", password));
    }

    /** 로그인에 성공하고 그 세션을 돌려준다. */
    public static MockHttpSession login(MockMvc mockMvc, String loginId) throws Exception {
        return (MockHttpSession) mockMvc.perform(loginRequest(mockMvc, loginId, PASSWORD))
                .andExpect(status().isOk())
                .andReturn()
                .getRequest()
                .getSession(false);
    }

    /** 응답이 마지막으로 준 XSRF-TOKEN 쿠키(지우는 쿠키 뒤에 새 쿠키가 오면 새 것). 없으면 시험을 실패시킨다. */
    public static Cookie latestCsrfCookie(MockHttpServletResponse response) {
        Cookie latest = null;
        for (Cookie cookie : response.getCookies()) {
            if ("XSRF-TOKEN".equals(cookie.getName()) && cookie.getMaxAge() != 0 && !cookie.getValue().isEmpty()) {
                latest = cookie;
            }
        }
        assertThat(latest).as("응답에 새 XSRF-TOKEN 쿠키가 있어야 한다").isNotNull();
        return latest;
    }
}
