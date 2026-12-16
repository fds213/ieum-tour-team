package com.ieumtour.member;

import static com.ieumtour.support.AdminLogin.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.service.*;
import com.ieumtour.support.TestcontainersConfig;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.*;
import org.springframework.security.core.context.*;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = {"ieum.social.kakao.id=example", "ieum.social.kakao.secret=example", "ieum.social.google.id="})
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class MemberSocialLoginTest {
    @Autowired MockMvc mvc;
    @Autowired MemberSocialLogin handler;
    @Autowired MemberSessions sessions;
    @Autowired MemberService members;
    static final String CONTEXT = HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY;

    @Test
    @DisplayName("설정이 없으면 시작을 막고, 로그인 요청은 제공자와 state가 맞을 때 한 번만 꺼낸다")
    void callback() throws Exception {
        mvc.perform(get("/oauth2/authorization/google")).andExpect(redirectedUrl(MemberSocialLogin.FAILURE));
        var session = new MockHttpSession();
        mvc.perform(get("/oauth2/authorization/kakao").session(session)).andExpect(status().is3xxRedirection());
        var login = (OAuth2AuthorizationRequest) session.getAttribute(OAuth2AuthorizationRequest.class.getName());
        var callback = new MockHttpServletRequest("GET", "/login/oauth2/code/naver");
        callback.setSession(session);
        callback.setParameter("state", login.getState());
        var response = new MockHttpServletResponse();
        assertThat(handler.removeAuthorizationRequest(callback, response)).isNull();
        callback.setRequestURI("/login/oauth2/code/kakao");
        callback.setParameter("state", "mismatch");
        assertThat(handler.removeAuthorizationRequest(callback, response)).isNull();
        callback.setParameter("state", login.getState());
        assertThat(handler.removeAuthorizationRequest(callback, response)).isSameAs(login);
        assertThat(handler.removeAuthorizationRequest(callback, response)).isNull();
    }

    /** 외부 통신 없이 인증 성공 직후부터 실행한다. */
    private String complete(MockHttpSession session) throws Exception {
        var request = new MockHttpServletRequest();
        request.setSession(session);
        var response = new MockHttpServletResponse();
        var user = new DefaultOAuth2User(List.of(), Map.of("id", "123"), "id");
        try {
            handler.success(request, response, new OAuth2AuthenticationToken(user, List.of(), "kakao"));
            return response.getRedirectedUrl();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @Sql("/member/fixtures.sql")
    @Sql(scripts = "/member/cleanup.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
    @DisplayName("관리자가 처음 온 계정으로 인증하면 가입 대기만 남고 관리자와 회원 권한은 없다")
    void pending() throws Exception {
        var session = login(mvc, "test-super");
        mvc.perform(get("/api/me").session(session)).andExpect(status().isForbidden());
        assertThat(complete(session)).isEqualTo("/signup/social");
        assertThat(sessions.form(session).provider()).isEqualTo(Provider.KAKAO);
        assertThat(session.getAttribute(CONTEXT)).isNull();
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session))).andExpect(status().isOk());
        assertThat(session.isInvalid()).isTrue();
        checkAdminLogout("/signup/social");
    }

    @Test
    @Transactional
    @DisplayName("기존 회원은 회원 정보로만 로그인하며 관리자 API를 쓸 수 없고 로그아웃에는 CSRF가 필요하다")
    void member() throws Exception {
        long id = members.createLinked(Provider.KAKAO, "123", "예시", "01000000000");
        var session = new MockHttpSession();
        assertThat(complete(session)).isEqualTo("/login/complete");
        var auth = ((SecurityContext) session.getAttribute(CONTEXT)).getAuthentication();
        assertThat(((MemberService.LoginMember) auth.getPrincipal()).id()).isEqualTo(id);
        mvc.perform(get("/api/admin/me").session(session)).andExpect(status().isForbidden());
        mvc.perform(post("/api/members/logout").session(session)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post("/api/members/logout").session(session))).andExpect(status().isOk());
        assertThat(session.isInvalid()).isTrue();
        checkAdminLogout("/login/complete");
    }

    /** A-01은 가입 대기 중이거나 회원으로 로그인했어도 성공한다. */
    private void checkAdminLogout(String target) throws Exception {
        var session = new MockHttpSession();
        assertThat(complete(session)).isEqualTo(target);
        mvc.perform(withCsrf(mvc, post("/api/admin/logout").session(session))).andExpect(status().isOk());
        assertThat(session.isInvalid()).isTrue();
    }
}
