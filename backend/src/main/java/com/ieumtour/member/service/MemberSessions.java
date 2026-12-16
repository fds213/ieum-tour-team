package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.member.dto.MemberSignupRequest;
import com.ieumtour.member.entity.MemberSocialAccount.Provider;
import com.ieumtour.member.service.MemberService.SignupResult;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.util.WebUtils;

@Service
@RequiredArgsConstructor
public class MemberSessions {
    public record SignupPending(Provider provider, String signupId) implements Serializable {}
    private record Pending(SignupPending form, String userId, Instant deadline) implements Serializable {}
    private static final String KEY = Pending.class.getName();
    private final MemberService members;
    private final Clock clock;

    /** 가입 폼에는 제공자 번호를 내보내지 않는다. */
    public void begin(HttpSession session, Provider provider, String userId) {
        var form = new SignupPending(provider, UUID.randomUUID().toString());
        session.setAttribute(KEY, new Pending(form, userId, clock.instant().plusSeconds(600)));
    }

    /** 로그인 시작이나 관리자 로그인 때 이전 가입 폼을 무효화한다. */
    public static void clear(HttpSession session) {
        if (session != null) {
            session.removeAttribute(KEY);
        }
    }

    /** 가입 대기 중에도 회원 로그아웃으로 세션을 끝낼 수 있다. */
    public boolean waiting(HttpSession session) {
        return session != null && session.getAttribute(KEY) instanceof Pending pending
                && clock.instant().isBefore(pending.deadline());
    }

    /** 조회해도 대기 시간을 늘리지 않는다. */
    public SignupPending form(HttpSession session) {
        return current(session).form();
    }

    /** 가입 대기가 없거나 만료됐으면 같은 오류로 답한다. */
    private Pending current(HttpSession session) {
        if (session != null && session.getAttribute(KEY) instanceof Pending pending) {
            if (clock.instant().isBefore(pending.deadline())) {
                return pending;
            }
            clear(session);
        }
        throw new BusinessException(MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
    }

    /** 같은 세션에서는 다른 탭이 새 계정으로 바꾸는 동안 예전 폼을 저장하지 않는다. */
    public SignupResult signup(HttpSession session, MemberSignupRequest form) {
        if (session == null) {
            throw new BusinessException(MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            Pending pending = current(session);
            if (!pending.form().signupId().equals(form.signupId())) {
                throw new BusinessException(MemberErrorCode.MEMBER_SIGNUP_EXPIRED);
            }
            // C-20의 가짜 본인인증은 항상 통과한다. 번호 소유를 증명하거나 계정을 합치지 않는다.
            try {
                var result = members.signup(pending.form().provider(), pending.userId(), form);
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
}
