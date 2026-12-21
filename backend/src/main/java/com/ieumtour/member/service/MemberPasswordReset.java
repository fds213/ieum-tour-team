package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.member.dto.MemberPasswordResetRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class MemberPasswordReset {
    private final PasswordEncoder encoder;
    private final PasswordResetLimiter limiter;
    private final MemberLocalAuthService auth;

    /** 한도를 넘겨도 새 해시를 먼저 계산해 응답 시간 차를 줄인다. 회원 행을 기다리기 전에 시도를 센다. */
    public void request(MemberPasswordResetRequest form) {
        String email = MemberEmail.normalize(form.email())
                .orElseThrow(() -> BusinessException.invalidField("email", "이메일 주소를 확인해 주세요."));
        MemberPasswordRule.problem(form.newPassword(), email).ifPresent(reason -> {
            throw BusinessException.invalidField("newPassword", reason);
        });
        String hash = encoder.encode(form.newPassword());
        if (!limiter.tryAcquire(email)) return;
        try {
            auth.resetPassword(email, form.phone(), hash);
        } catch (PessimisticLockingFailureException timeout) {
            // 3초 안에 행을 잠그지 못해도 계정 유무나 처리 결과를 알리지 않는다.
        }
    }
}
