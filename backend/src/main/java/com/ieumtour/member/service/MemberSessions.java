package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.member.dto.MemberSignupRequest;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSignupService.MemberSignupResponse;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

@Service
@RequiredArgsConstructor
public class MemberSessions {
    public record MemberSignupPending(Provider provider, String signupId) implements Serializable {}
    record Pending(MemberSignupPending form, String userId, Instant deadline) implements Serializable {
        /** 세션 진단에도 계정 번호를 노출하지 않는다. */
        @Override
        public String toString() {
            return "Pending[provider=" + form.provider() + "]";
        }
    }
    private static final String KEY = Pending.class.getName();
    private final Clock clock;
    private final MemberSignupService signups;
    private final HttpServletRequest currentRequest;

    /** 잠금을 기다린 요청의 인증이 지금도 세션에 남아 있어야 한다. 같은 회원이 다시 로그인해도 다른 인증이다. */
    public boolean current(LoginMember login) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getPrincipal() != login) {
            return false;
        }
        // DB 잠금을 잡은 채 로그인 처리를 기다리지 않는다. 세션에 새 인증이 저장되거나 삭제된 시점이 기준이다.
        HttpSession session = currentRequest.getSession(false);
        try {
            return session != null && stored(session, auth);
        } catch (IllegalStateException ended) {
            return false;
        }
    }

    /** 로그인·로그아웃과 같은 잠금 안에서 대조하고 끝내야 그 사이에 새 인증이 저장되지 않는다. */
    static void endIfCurrent(HttpServletRequest request, Authentication original) {
        HttpSession session = request.getSession(false);
        try {
            if (session != null) {
                synchronized (WebUtils.getSessionMutex(session)) {
                    if (stored(session, original)) {
                        session.invalidate();
                    }
                }
            }
        } catch (IllegalStateException ended) {
            // 다른 요청이 먼저 끝냈다.
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    /** 로그인 때마다 새 인증 객체를 저장한다. 계정·시각·판 번호가 모두 같아도 값으로 비교하지 않는다. */
    private static boolean stored(HttpSession session, Authentication original) {
        Object value = session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        return original != null && value instanceof SecurityContext context && context.getAuthentication() == original;
    }

    /** 세션 번호가 바뀐 뒤 소셜 요청과 가입 대기를 지우고 새 회원 권한만 저장한다. */
    public static void start(HttpServletRequest request, HttpServletResponse response, LoginMember login) {
        MemberSocialLogin.reset(request.getSession(false));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                login, null, List.of(new SimpleGrantedAuthority("ROLE_MEMBER"))));
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
    }

    /** 다른 탭이 잠금을 얻기 전이나 기다리는 동안 로그아웃했으면 이전 세션에서 작업하지 않는다. */
    public static boolean withCurrent(HttpSession session, HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws IOException, ServletException {
        Object mutex;
        try {
            mutex = WebUtils.getSessionMutex(session);
        } catch (IllegalStateException ended) {
            return false;
        }
        synchronized (mutex) {
            if (request.getSession(false) != session) {
                return false;
            }
            chain.doFilter(request, response);
            return true;
        }
    }

    /** 가입 폼에는 제공자 번호를 내보내지 않는다. */
    public void begin(HttpSession session, Provider provider, String userId) {
        var form = new MemberSignupPending(provider, UUID.randomUUID().toString());
        session.setAttribute(KEY, new Pending(form, userId, clock.instant().plusSeconds(600)));
    }

    /** 로그인 시작이나 관리자 로그인 때 이전 가입 폼을 무효화한다. */
    public static void clear(HttpSession session) {
        if (session != null) {
            session.removeAttribute(KEY);
        }
    }

    /** 가입 제출과 회원 로그아웃 때 현재 대기가 유효한지 확인한다. */
    public boolean waiting(HttpSession session) {
        return unexpired(session) != null;
    }

    /** 현재 대기 하나를 읽고 기한이 지났으면 지운다. */
    private Pending unexpired(HttpSession session) {
        if (session != null && session.getAttribute(KEY) instanceof Pending pending) {
            if (clock.instant().isBefore(pending.deadline())) {
                return pending;
            }
            clear(session);
        }
        return null;
    }

    /** 조회해도 대기 시간을 늘리지 않는다. */
    public MemberSignupPending form(HttpSession session) {
        return current(session).form();
    }

    /** 가입 대기가 없거나 만료됐으면 같은 오류로 답한다. */
    private Pending current(HttpSession session) {
        Pending pending = unexpired(session);
        if (pending != null) {
            return pending;
        }
        throw new BusinessException(MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
    }

    /** 제출한 폼이 같은 세션의 현재 가입 대기와 맞을 때만 서버가 보관한 제공자 번호를 꺼낸다. */
    Pending account(HttpSession session, String signupId) {
        Pending pending = current(session);
        if (!pending.form().signupId().equals(signupId)) {
            throw new BusinessException(MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
        }
        return pending;
    }

    /** SecurityConfig가 세션 잠금을 잡은 동안 양식을 대조하고, 저장이 끝나거나 중복일 때만 대기를 지운다. */
    public MemberSignupResponse signup(HttpSession session, MemberSignupRequest form) {
        Pending pending = account(session, form.signupId());
        try {
            var result = signups.signup(pending, form.name(), form.phone(), form.termIds());
            clear(session);
            return result;
        } catch (BusinessException e) {
            if (e.getErrorCode() == MemberErrorCode.MEMBER_ALREADY_REGISTERED) {
                clear(session);
            }
            throw e;
        }
    }
}
