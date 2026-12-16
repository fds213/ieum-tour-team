package com.ieumtour.member.service;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.member.service.MemberService.LoginMember;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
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
    private final MemberService members;
    private final Clock clock;
    private final AdminSessionFilter.ErrorWriter errors;

    /** 회원 전용 API와 신청에서 만료·중지된 회원을 비회원으로 처리하지 않는다. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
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
