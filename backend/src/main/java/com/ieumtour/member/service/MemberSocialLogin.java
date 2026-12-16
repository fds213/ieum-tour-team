package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

@Service
@RequiredArgsConstructor
public class MemberSocialLogin implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final String REQUEST = OAuth2AuthorizationRequest.class.getName();
    public static final String FAILURE = "/login?error=social";
    private final ClientRegistrationRepository clients;
    private final MemberSessions sessions;
    private final MemberService members;

    /** 같은 세션의 로그인 시작·콜백과 가입을 한 번에 하나만 처리한다. */
    public void guard(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        var request = (HttpServletRequest) req;
        var response = (HttpServletResponse) res;
        String path = request.getRequestURI();
        String registrationId = path.substring(path.lastIndexOf('/') + 1);
        boolean start = path.startsWith("/oauth2/authorization/");
        if (!"GET".equals(request.getMethod()) || registrationId.isBlank()
                || !(path.equals("/oauth2/authorization/" + registrationId)
                        || path.equals("/login/oauth2/code/" + registrationId))) {
            response.sendRedirect(FAILURE);
            return;
        }
        var client = clients.findByRegistrationId(registrationId);
        if (client == null || "unset".equals(client.getClientId())) {
            response.sendRedirect(FAILURE);
            return;
        }
        HttpSession session = request.getSession(start);
        if (session == null) {
            response.sendRedirect(FAILURE);
            return;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            if (start) {
                reset(session);
            }
            chain.doFilter(request, response);
        }
    }

    /** 이전 소셜 로그인과 가입 대기를 함께 폐기한다. */
    public static void reset(HttpSession session) {
        if (session != null) {
            MemberSessions.clear(session);
            session.removeAttribute(REQUEST);
        }
    }

    /** 브라우저가 보낸 복귀 주소 대신 Spring이 만든 로그인 요청 하나만 보관한다. */
    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest login, HttpServletRequest request,
            HttpServletResponse response) {
        request.getSession().setAttribute(REQUEST, login);
    }

    /** 제공자와 state가 모두 일치해야 코드를 교환한다. */
    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        var session = request.getSession(false);
        if (session == null || !(session.getAttribute(REQUEST) instanceof OAuth2AuthorizationRequest login)) {
            return null;
        }
        String provider = login.getAttribute(OAuth2ParameterNames.REGISTRATION_ID);
        return request.getRequestURI().equals("/login/oauth2/code/" + provider)
                        && login.getState().equals(request.getParameter("state")) ? login : null;
    }

    /** 처리한 요청은 다시 쓸 수 없다. */
    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
            HttpServletResponse response) {
        var login = loadAuthorizationRequest(request);
        if (login != null) {
            request.getSession().removeAttribute(REQUEST);
        }
        return login;
    }

    /** 구글은 검증된 ID 토큰의 sub, 카카오·네이버는 MemberOAuth가 추린 번호를 쓴다. */
    static String userId(Provider provider, OAuth2AuthenticationToken token) {
        var user = token.getPrincipal();
        Object id = switch (provider) {
            case GOOGLE -> user instanceof OidcUser oidc ? oidc.getIdToken().getSubject() : null;
            case KAKAO, NAVER -> user.getAttributes().get("id");
        };
        if (!(id instanceof String value) || value.isBlank() || value.length() > 255 || value.indexOf(0) >= 0) {
            throw new IllegalArgumentException();
        }
        return value;
    }

    /** Spring이 세션 번호를 교체한 다음, 원본 응답 대신 우리 로그인 정보 또는 가입 대기만 남긴다. */
    public void success(HttpServletRequest request, HttpServletResponse response, Authentication auth)
            throws IOException {
        var token = (OAuth2AuthenticationToken) auth;
        var holder = SecurityContextHolder.createEmptyContext();
        SecurityContextHolder.setContext(holder);
        var repository = new HttpSessionSecurityContextRepository();
        repository.saveContext(holder, request, response);
        try {
            Provider provider = Provider.valueOf(token.getAuthorizedClientRegistrationId().toUpperCase(Locale.ROOT));
            String userId = userId(provider, token);
            var login = members.login(provider, userId);
            if (login.isEmpty()) {
                sessions.begin(request.getSession(), provider, userId);
                response.sendRedirect("/signup/social");
                return;
            }
            holder.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                    login.get(), null, List.of(new SimpleGrantedAuthority("ROLE_MEMBER"))));
            repository.saveContext(holder, request, response);
            response.sendRedirect("/login/complete");
        } catch (BusinessException | IllegalArgumentException invalid) {
            response.sendRedirect(FAILURE);
        }
    }
}
