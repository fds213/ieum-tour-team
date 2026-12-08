package com.ieumtour.member.service;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.exception.ErrorCode;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.service.AdminAuthService.SessionStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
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
 *   <li>로그인한 지 {@link #MAX_SESSION_AGE}가 지났으면 그 사이 계속 썼어도 세션을 끝내고 401(절대 수명, member.md 1.1). 계정을
 *       읽기 전에 본다. 시각은 서버 시계({@code ClockConfig})로 잰다 — 시험에서 시계를 옮겨 확인한다.
 *   <li>계정이 없거나·사용 중지거나·역할이 SUPER가 아니거나·세션 판 번호가 다르면 세션을 끝내고 401. {@code XSRF-TOKEN} 쿠키는 세션과
 *       따로라 그대로 둔다 — 지우면 화면이 로그인 화면에서 바로 보내는 로그인이 403이 된다. 끝내기 직전에 세션에 저장된 로그인
 *       정보를 다시 읽어, 같은 세션의 비밀번호 바꾸기가 새 판 번호를 저장해 두었으면 끝내지 않는다.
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

    /**
     * 로그인한 뒤 세션을 쓸 수 있는 가장 긴 시간(절대 수명, member.md 1.1). 30분 동안 요청이 없으면 끝나는 것(Spring Boot 기본)과
     * 따로, 30분마다 요청을 보내도 이 시간이 지나면 다시 로그인한다 — 훔친 세션 쿠키로 세션을 끝없이 살리지 못하게.
     */
    public static final Duration MAX_SESSION_AGE = Duration.ofHours(12);

    private final AdminAuthService adminAuthService;
    private final Clock clock;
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
        if (isTooOld(loginAdmin)) {
            AdminSessions.end(request);
            errorWriter.write(response, CommonErrorCode.UNAUTHORIZED);
            return;
        }
        SessionStatus status = adminAuthService.checkSession(loginAdmin.getId(), loginAdmin.getSessionVersion());
        if (status == SessionStatus.ENDED) {
            status = recheckWithStoredLoginAdmin(request, loginAdmin);
        }
        if (status == SessionStatus.ENDED) {
            AdminSessions.end(request);
            errorWriter.write(response, CommonErrorCode.UNAUTHORIZED);
            return;
        }
        if (status == SessionStatus.PASSWORD_CHANGE_REQUIRED && !BEFORE_PASSWORD_CHANGE.matches(request)) {
            errorWriter.write(response, CommonErrorCode.ADMIN_PASSWORD_CHANGE_REQUIRED);
            return;
        }
        chain.doFilter(request, response);
    }

    /** 로그인한 지 절대 수명이 지났는가 — 지금이 로그인 시각 + 12시간과 같거나 뒤다. */
    private boolean isTooOld(LoginAdmin loginAdmin) {
        return !clock.instant().isBefore(loginAdmin.getLoggedInAt().plus(MAX_SESSION_AGE));
    }

    /** 관리자 권한({@code ROLE_ADMIN})을 가진 로그인인가. */
    private static boolean isAdmin(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
    }

    /**
     * 세션을 끝내기 직전에 세션에 지금 저장된 로그인 정보를 다시 읽는다(이슈 #47 2). 같은 세션에서 비밀번호를 바꾼 요청이 이 요청보다
     * 먼저 끝나 새 판 번호를 저장했으면, 이 요청은 바꾸기 전 번호를 들고 있어도 세션을 끝내지 않고 새 로그인 정보로 이어 간다.
     * 저장된 것도 DB와 다르면(또는 다른 관리자거나 같은 번호면) 그대로 끝낸다.
     */
    private SessionStatus recheckWithStoredLoginAdmin(HttpServletRequest request, LoginAdmin loginAdmin) {
        Optional<LoginAdmin> stored = AdminSessions.newerStoredLoginAdmin(request, loginAdmin);
        if (stored.isEmpty()) {
            return SessionStatus.ENDED;
        }
        SessionStatus status = adminAuthService.checkSession(stored.get().getId(), stored.get().getSessionVersion());
        if (status != SessionStatus.ENDED) {
            AdminSessions.useForThisRequest(stored.get());
        }
        return status;
    }
}
