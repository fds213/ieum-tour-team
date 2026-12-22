package com.ieumtour.member.service;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.member.service.MemberService.LoginMember;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

@RequiredArgsConstructor
public class MemberSessionFilter extends OncePerRequestFilter {
    public static final String MEMBER_LOGIN = "memberLogin";
    private static final RequestMatcher ME = PathPatternRequestMatcher.withDefaults().matcher("/api/me/**");
    private static final RequestMatcher BOOKING = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/reservations");
    private static final RequestMatcher CARD_ORDER = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/me/reservations/{reservationNo}/card-payments");
    private static final RequestMatcher CARD_CONFIRM = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/me/reservations/{reservationNo}/card-payments/{orderId}/confirm");
    private static final RequestMatcher SIGNUP = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/members");
    private static final RequestMatcher RESET = PathPatternRequestMatcher.withDefaults()
            .matcher(HttpMethod.POST, "/api/auth/password-reset");
    private final MemberService members;
    private final MemberSessions sessions;
    private final Clock clock;
    private final AdminSessionFilter.ErrorWriter errors;
    private final boolean resetEnabled;

    /** 회원 전용 API와 신청에서 만료·중지된 회원을 비회원으로 처리하지 않는다. */
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // 가짜 계정 전용 시험 환경이 아니면 CSRF 확인 직후, 본문을 읽기 전에 막는다.
        if (!resetEnabled && RESET.matches(request)) {
            errors.write(response, CommonErrorCode.FORBIDDEN);
            return;
        }
        // CSRF 검사 다음, 가입 양식 검사 전에 만료를 알려 화면이 로그인을 다시 시작하게 한다.
        if (SIGNUP.matches(request) && !sessions.waiting(request.getSession(false))) {
            errors.write(response, MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
            return;
        }
        boolean required = ME.matches(request);
        boolean booking = BOOKING.matches(request);
        // 작성 중 세션이 사라진 회원 신청은 본문 검사 전에 거절한다. 표시는 권한을 주지 않는다.
        if (booking && request.getHeader("X-Member-Reservation") != null) {
            var intent = request.getHeaders("X-Member-Reservation");
            if (!"true".equals(intent.nextElement()) || intent.hasMoreElements()) {
                errors.write(response, CommonErrorCode.INVALID_INPUT);
                return;
            }
            required = true;
        }
        Authentication auth = null;
        if (required || booking) {
            auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof LoginMember login) {
                if (login.validAt(clock.instant())) {
                    members.active(login).ifPresent(me -> request.setAttribute("memberMe", me));
                }
                if (request.getAttribute("memberMe") == null) {
                    MemberSessions.endIfCurrent(request, auth);
                    errors.write(response, CommonErrorCode.UNAUTHORIZED);
                    return;
                }
                // 로그아웃은 공유 SecurityContext의 인증도 지운다. 예약에는 여기서 확인한 회원을 넘긴다.
                request.setAttribute(MEMBER_LOGIN, login);
            } else if (required) {
                errors.write(response, CommonErrorCode.UNAUTHORIZED);
                return;
            }
        }
        chain.doFilter(request, response);
        // 좌석이나 예약 잠금을 기다리다 만료·사용 중지·비밀번호 재설정으로 거절된 세션도 끝낸다.
        if (response.getStatus() == 401 && request.getAttribute("memberMe") != null
                && (booking || CARD_ORDER.matches(request) || CARD_CONFIRM.matches(request))) {
            MemberSessions.endIfCurrent(request, auth);
        }
    }
}
