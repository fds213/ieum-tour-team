package com.ieumtour;

import static com.ieumtour.support.AdminLogin.PASSWORD;
import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.latestCsrfCookie;
import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.loginRequest;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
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
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * 서버 전체를 진짜 PostgreSQL(Testcontainers)과 함께 띄워 공통 응답과 보안 설정({@code SecurityConfig})을 확인한다.
 * 로그인은 시험용 관리자(src/test/resources/member/fixtures.sql)로 한다. 잠금·세션 끊기는 {@code member/AdminLoginApiTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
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
    @DisplayName("관리자 계정으로 로그인하면 그 세션으로 관리자 API를 부를 수 있고, 로그아웃하면 다시 401")
    void loginAndLogout() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");

        mockMvc.perform(get("/api/admin/categories").session(session)).andExpect(status().isOk());

        mockMvc.perform(withCsrf(mockMvc, post("/api/admin/logout").session(session))).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/categories").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("로그인·로그아웃 응답이 새 XSRF-TOKEN 쿠키를 줘서, 화면은 GET 없이 바로 로그아웃하고 다시 로그인할 수 있다")
    void csrfTokenSurvivesLoginAndLogout() throws Exception {
        Cookie beforeLogin = csrfCookie(mockMvc);
        MvcResult login = mockMvc.perform(withCsrf(
                        post("/api/admin/login").param("username", "test-super").param("password", PASSWORD),
                        beforeLogin))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) login.getRequest().getSession(false);
        Cookie afterLogin = latestCsrfCookie(login.getResponse());
        assertThat(afterLogin.getValue()).isNotEqualTo(beforeLogin.getValue());

        MvcResult logout = mockMvc.perform(withCsrf(post("/api/admin/logout").session(session), afterLogin))
                .andExpect(status().isOk())
                .andReturn();
        Cookie afterLogout = latestCsrfCookie(logout.getResponse());
        assertThat(afterLogout.getValue()).isNotEqualTo(afterLogin.getValue());

        mockMvc.perform(withCsrf(
                        post("/api/admin/login").param("username", "test-super").param("password", PASSWORD),
                        afterLogout))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("비밀번호가 틀리면 401 LOGIN_FAILED")
    void wrongPassword() throws Exception {
        mockMvc.perform(loginRequest(mockMvc, "test-super", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("LOGIN_FAILED"));
    }

    @Test
    @DisplayName("CSRF 값 없이 보낸 로그인은 403 — 다른 사이트가 몰래 보낸 요청을 막는다")
    void loginWithoutCsrf() throws Exception {
        mockMvc.perform(post("/api/admin/login").param("username", "test-super").param("password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @DisplayName("세션 없이 보낸 GET이 아닌 관리자 API는 CSRF 값이 맞으면 401, 머리글·쿠키가 없거나 다르면 403 (member.md 1.1)")
    void csrfCheckedBeforeLogin() throws Exception {
        Cookie token = csrfCookie(mockMvc);
        mockMvc.perform(withCsrf(post("/api/admin/products"), token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(post("/api/admin/products").cookie(token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
        mockMvc.perform(post("/api/admin/products").header("X-XSRF-TOKEN", token.getValue()))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/admin/products").cookie(token).header("X-XSRF-TOKEN", "other-value"))
                .andExpect(status().isForbidden());
    }
}
