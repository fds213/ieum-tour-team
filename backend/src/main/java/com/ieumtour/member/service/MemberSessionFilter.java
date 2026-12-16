package com.ieumtour.member.service;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.member.service.MemberService.LoginMember;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

@RequiredArgsConstructor
public class MemberSessionFilter extends OncePerRequestFilter {
    private static final RequestMatcher ME = PathPatternRequestMatcher.withDefaults().matcher("/api/me/**");
    private static final RequestMatcher BOOKING = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/reservations");
    private static final RequestMatcher SIGNUP = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/members");
    private final MemberService members;
    private final MemberSessions sessions;
    private final Clock clock;
    private final AdminSessionFilter.ErrorWriter errors;

    /** 회원 전용 API와 신청에서 만료·중지된 회원을 비회원으로 처리하지 않는다. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // CSRF 검사 다음, 가입 양식 검사 전에 만료를 알려 화면이 로그인을 다시 시작하게 한다.
        if (SIGNUP.matches(request) && !sessions.waiting(request.getSession(false))) {
            errors.write(response, MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
            return;
        }
        boolean required = ME.matches(request);
        if (required || BOOKING.matches(request)) {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof LoginMember login) {
                if (clock.instant().isBefore(login.loggedInAt().plus(Duration.ofHours(12)))) {
                    members.active(login.id()).ifPresent(me -> request.setAttribute("memberMe", me));
                }
                if (request.getAttribute("memberMe") == null) {
                    AdminSessions.end(request);
                    errors.write(response, CommonErrorCode.UNAUTHORIZED);
                    return;
                }
            } else if (required) {
                errors.write(response, CommonErrorCode.UNAUTHORIZED);
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
