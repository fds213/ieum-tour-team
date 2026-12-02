package com.ieumtour;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.TestcontainersConfig;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 서버 전체를 진짜 PostgreSQL(Testcontainers)과 함께 띄워 공통 응답과 보안 설정({@code SecurityConfig})을 확인한다.
 * 개발용 관리자 계정은 시험용 값으로 넣는다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@TestPropertySource(properties = {"app.dev-admin.username=test-admin", "app.dev-admin.password=test-password"})
class IeumTourApplicationTests {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("GET /api/ping 은 공통 응답 형식으로 pong 을 돌려주고, CSRF 쿠키(XSRF-TOKEN)를 준다")
    void ping() throws Exception {
        mockMvc.perform(get("/api/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.message").value("pong"))
                .andExpect(jsonPath("$.error").value(nullValue()))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    @DisplayName("없는 주소는 404 NOT_FOUND 를 공통 응답 형식으로")
    void notFound() throws Exception {
        mockMvc.perform(get("/api/no-such-thing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("로그인하지 않고 관리자 API를 부르면 401 UNAUTHORIZED (로그인 화면으로 넘기지 않는다)")
    void adminApiNeedsLogin() throws Exception {
        mockMvc.perform(get("/api/admin/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
    }

    @Test
    @WithMockUser(roles = "MEMBER")
    @DisplayName("관리자가 아닌 사용자가 관리자 API를 부르면 403 FORBIDDEN")
    void adminApiNeedsAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/products"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("개발용 관리자 계정으로 로그인하면 그 세션으로 관리자 API를 부를 수 있고, 로그아웃하면 다시 401")
    void loginAndLogout() throws Exception {
        MockHttpSession session = (MockHttpSession) mockMvc.perform(withCsrf(post("/api/admin/login")
                        .param("username", "test-admin")
                        .param("password", "test-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andReturn()
                .getRequest()
                .getSession(false);

        mockMvc.perform(get("/api/admin/categories").session(session)).andExpect(status().isOk());

        mockMvc.perform(withCsrf(post("/api/admin/logout").session(session))).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/categories").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("로그인·로그아웃 응답이 새 XSRF-TOKEN 쿠키를 줘서, 화면은 GET 없이 바로 로그아웃하고 다시 로그인할 수 있다")
    void csrfTokenSurvivesLoginAndLogout() throws Exception {
        MvcResult login = mockMvc.perform(withCsrf(post("/api/admin/login")
                        .param("username", "test-admin")
                        .param("password", "test-password")))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        Cookie afterLogin = latestCsrfCookie(login.getResponse());

        MvcResult logout = mockMvc.perform(post("/api/admin/logout")
                        .session(session)
                        .cookie(afterLogin)
                        .header("X-XSRF-TOKEN", afterLogin.getValue()))
                .andExpect(status().isOk())
                .andReturn();
        Cookie afterLogout = latestCsrfCookie(logout.getResponse());

        mockMvc.perform(post("/api/admin/login")
                        .param("username", "test-admin")
                        .param("password", "test-password")
                        .cookie(afterLogout)
                        .header("X-XSRF-TOKEN", afterLogout.getValue()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("비밀번호가 틀리면 401 LOGIN_FAILED")
    void wrongPassword() throws Exception {
        mockMvc.perform(withCsrf(post("/api/admin/login").param("username", "test-admin").param("password", "wrong")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"));
    }

    @Test
    @DisplayName("CSRF 값 없이 보낸 로그인은 403 — 다른 사이트가 몰래 보낸 요청을 막는다")
    void loginWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/admin/login").param("username", "test-admin").param("password", "test-password"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    /**
     * 화면이 하듯이 CSRF 값을 붙인다: GET 응답으로 받은 XSRF-TOKEN 쿠키를 돌려보내고, 같은 값을 X-XSRF-TOKEN 머리글에 넣는다.
     * (시험 도구의 {@code csrf()}는 쓰지 않는다 — 한 번 쓰면 같은 시험 문맥의 CSRF 저장소를 바꿔 다른 시험에 영향을 준다.)
     */
    private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) throws Exception {
        Cookie token = mockMvc.perform(get("/api/ping")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        return request.cookie(token).header("X-XSRF-TOKEN", token.getValue());
    }

    /** 응답이 마지막으로 준 XSRF-TOKEN 쿠키(지우는 쿠키 뒤에 새 쿠키가 오면 새 것). 없으면 시험을 실패시킨다. */
    private static Cookie latestCsrfCookie(MockHttpServletResponse response) {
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
