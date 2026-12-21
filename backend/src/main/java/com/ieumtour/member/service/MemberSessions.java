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
