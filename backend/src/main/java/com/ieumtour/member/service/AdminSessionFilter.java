package com.ieumtour.member.service;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.exception.ErrorCode;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.service.AdminAuthService.SessionStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 관리자 API 요청마다 세션을 아직 쓸 수 있는지 보는 필터(member.md 1.4·1.5, 이슈 #47 2). {@code SecurityConfig}가 주소별 권한
 * 확인({@code AuthorizationFilter}) 바로 뒤에 끼운다. 스프링 빈({@code @Component})으로 두지 않는다 — 빈이면 Spring Boot가 보안 필터
 * 밖의 일반 필터로도 한 번 더 건다.
 *
 * <ul>
 *   <li>관리자 권한으로 통과한 {@code /api/admin/**} 요청만 본다. 로그인 안 함(401)·관리자 아님(403)은 Spring Security가 먼저 가르고,
 *       로그인·로그아웃 요청은 앞의 필터가 처리해 여기로 오지 않는다.
 *   <li>계정이 없거나·사용 중지거나·역할이 SUPER가 아니거나·세션 판 번호가 다르면 세션을 끝내고 401. {@code XSRF-TOKEN} 쿠키는 세션과
 *       따로라 그대로 둔다 — 지우면 화면이 로그인 화면에서 바로 보내는 로그인이 403이 된다.
 *   <li>임시 비밀번호를 아직 바꾸지 않았으면 방식과 주소가 모두 맞는 셋(로그아웃·내 정보·비밀번호 바꾸기) 밖은
 *       403 {@code ADMIN_PASSWORD_CHANGE_REQUIRED}.
 * </ul>
 */
@RequiredArgsConstructor
public class AdminSessionFilter extends OncePerRequestFilter {

    private static final RequestMatcher ADMIN_API = PathPatternRequestMatcher.withDefaults().matcher("/api/admin/**");

    /** 임시 비밀번호를 바꾸기 전에도 부를 수 있는 셋(member.md 1.4). 주소가 같아도 방식이 다르면 막는다. */
    private static final RequestMatcher BEFORE_PASSWORD_CHANGE = new OrRequestMatcher(
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/api/admin/logout"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.GET, "/api/admin/me"),
            PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.PUT, "/api/admin/me/password"));

    private final AdminAuthService adminAuthService;
    private final ErrorWriter errorWriter;

    /** 실패 응답을 공통 형식으로 쓰는 방법. {@code SecurityConfig}가 넘긴다. */
    @FunctionalInterface
    public interface ErrorWriter {

        /** 이 오류 코드의 상태와 문장으로 응답을 쓴다. */
        void write(HttpServletResponse response, ErrorCode errorCode) throws IOException;
    }

    /** 관리자 API가 아니면 거르지 않는다. */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !ADMIN_API.matches(request);
    }

    /** 관리자로 로그인한 요청이면 DB의 계정과 견주어 통과·401·403을 정한다. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !isAdmin(authentication)) {
            chain.doFilter(request, response);
            return;
        }
        if (!(authentication.getPrincipal() instanceof LoginAdmin loginAdmin)) {
            errorWriter.write(response, CommonErrorCode.UNAUTHORIZED);
            return;
        }
        SessionStatus status = adminAuthService.checkSession(loginAdmin.getId(), loginAdmin.getSessionVersion());
        if (status == SessionStatus.ENDED) {
            endSession(request);
            errorWriter.write(response, CommonErrorCode.UNAUTHORIZED);
            return;
        }
        if (status == SessionStatus.PASSWORD_CHANGE_REQUIRED && !BEFORE_PASSWORD_CHANGE.matches(request)) {
            errorWriter.write(response, CommonErrorCode.ADMIN_PASSWORD_CHANGE_REQUIRED);
            return;
        }
        chain.doFilter(request, response);
    }

    /** 관리자 권한({@code ROLE_ADMIN})을 가진 로그인인가. */
    private static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
    }

    /** 세션만 끝낸다. 로그아웃 처리기를 부르지 않는다 — 그러면 XSRF-TOKEN 쿠키까지 지운다. */
    private static void endSession(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            try {
                session.invalidate();
            } catch (IllegalStateException alreadyInvalidated) {
                // 같은 세션의 다른 요청이 먼저 끝냈다(화면이 API 여럿을 한꺼번에 부를 때). 이미 끝난 것이니 그대로 401이다.
            }
        }
        SecurityContextHolder.clearContext();
    }
}
