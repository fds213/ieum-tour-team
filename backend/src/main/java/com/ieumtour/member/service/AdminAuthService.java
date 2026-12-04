package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.dto.AdminMe;
import com.ieumtour.member.entity.AdminUser;
import com.ieumtour.member.repository.AdminUserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 로그인·세션 확인·내 정보(docs/api/member.md 1장·A-01, 구조와 이유는 이슈 #47).
 * 로그인 요청은 {@code AdminAuthenticationProvider}가, 관리자 API 요청마다의 세션 확인은 {@code AdminSessionFilter}가 부른다.
 */
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** 로그인 결과의 갈래. */
    public enum LoginOutcome {
        SUCCESS,
        /** 비밀번호가 틀렸다 — 틀린 횟수를 더했다. */
        WRONG_PASSWORD,
        /** 없는 아이디 — 비밀번호를 견주지 않았다. */
        NOT_FOUND,
        /** 잠김·사용 중지·SUPER가 아닌 역할 — 비밀번호를 견주지 않았고 아무것도 바꾸지 않았다. */
        NOT_ALLOWED
    }

    /** 로그인 결과. 성공이면 세션에 담을 로그인 정보가 있다. */
    public record LoginResult(LoginOutcome outcome, LoginAdmin loginAdmin) {}

    /** 관리자 API 요청 때 세션의 상태. */
    public enum SessionStatus {
        VALID,
        /** 쓸 수 있지만 임시 비밀번호를 아직 바꾸지 않았다(member.md 1.4). */
        PASSWORD_CHANGE_REQUIRED,
        /** 계정이 없거나·사용 중지거나·SUPER가 아니거나·판 번호가 다르다 — 세션을 끝낸다(member.md 1.5). */
        ENDED
    }

    /**
     * 아이디·비밀번호를 확인하고 결과를 적는다(member.md 1.3). 계정 행을 잠근 채 잠금·상태 확인 → 비밀번호 확인 → 횟수 기록을
     * 한 트랜잭션에서 차례로 한다. 실패해도 예외를 던지지 않고 결과로 돌려준다 — 던지면 트랜잭션이 되돌려져 더한 횟수까지 사라진다.
     * 행 잠금을 3초 안에 얻지 못하면 {@code PessimisticLockingFailureException}이 나고 아무것도 바뀌지 않는다.
     */
    @Transactional
    public LoginResult login(String loginId, String rawPassword) {
        Optional<AdminUser> found = adminUserRepository.findByLoginIdForUpdate(loginId);
        if (found.isEmpty()) {
            return new LoginResult(LoginOutcome.NOT_FOUND, null);
        }
        AdminUser admin = found.get();
        Instant now = clock.instant();
        if (admin.isLocked(now) || !admin.canLogin()) {
            return new LoginResult(LoginOutcome.NOT_ALLOWED, null);
        }
        if (!passwordEncoder.matches(rawPassword, admin.getPasswordHash())) {
            admin.recordLoginFailure(now);
            return new LoginResult(LoginOutcome.WRONG_PASSWORD, null);
        }
        admin.recordLoginSuccess(now);
        return new LoginResult(LoginOutcome.SUCCESS, admin.toLoginAdmin());
    }

    /** 이 관리자의 이 판 번호 세션을 아직 쓸 수 있는지 본다(member.md 1.4·1.5). 행을 잠그지 않고 번호로 다시 읽는다. */
    @Transactional(readOnly = true)
    public SessionStatus checkSession(Long adminId, int sessionVersion) {
        return adminUserRepository.findById(adminId)
                .filter(admin -> admin.acceptsSession(sessionVersion))
                .map(admin -> admin.isPasswordChangeRequired()
                        ? SessionStatus.PASSWORD_CHANGE_REQUIRED
                        : SessionStatus.VALID)
                .orElse(SessionStatus.ENDED);
    }

    /** 내 정보(A-01 {@code GET /api/admin/me}). 로그인 정보의 번호로 DB를 다시 읽어 임시 비밀번호 여부가 늘 최신이다. */
    @Transactional(readOnly = true)
    public AdminMe getMe(Long adminId) {
        return adminUserRepository.findById(adminId)
                .map(AdminMe::from)
                .orElseThrow(() -> new BusinessException(CommonErrorCode.UNAUTHORIZED));
    }
}
