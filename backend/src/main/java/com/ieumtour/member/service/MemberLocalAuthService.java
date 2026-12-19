package com.ieumtour.member.service;

import com.ieumtour.member.entity.Member;
import com.ieumtour.member.repository.MemberRepository;
import com.ieumtour.member.service.MemberService.LoginMember;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MemberLocalAuthService {
    record Result(LoginMember login, boolean compared) {
        static final Result SKIPPED = new Result(null, false);
        static final Result WRONG_PASSWORD = new Result(null, true);
    }

    private final MemberRepository members;
    private final PasswordEncoder encoder;
    private final Clock clock;

    /** 로그인과 같은 행을 잠근 뒤 사용 가능한 자체 계정의 등록 번호만 대조한다. */
    @Transactional
    public void resetPassword(String email, String phone, String hash) {
        members.findByEmailForUpdate(email)
                .filter(member -> member.getStatus() == Member.Status.ACTIVE && !member.isLocked(clock.instant()))
                .filter(member -> member.getPhone().equals(phone))
                .ifPresent(member -> member.resetPassword(hash));
    }

    /** 행을 잠근 뒤 시각을 읽는다. 실패 횟수까지 되돌아가지 않도록 실패도 결과로 돌려준다. */
    @Transactional
    public Result login(String email, String password) {
        var found = members.findByEmailForUpdate(email);
        var now = clock.instant();
        if (found.isEmpty() || found.get().getStatus() != Member.Status.ACTIVE || found.get().isLocked(now)) {
            return Result.SKIPPED;
        }
        Member member = found.get();
        if (!encoder.matches(password, member.getPasswordHash())) {
            member.recordLoginFailure(clock.instant());
            return Result.WRONG_PASSWORD;
        }
        var loggedInAt = clock.instant();
        member.recordLoginSuccess(loggedInAt);
        return new Result(new LoginMember(member.getId(), loggedInAt, member.getSessionVersion()), true);
    }
}
