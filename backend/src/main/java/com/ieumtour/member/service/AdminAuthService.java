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
 * 관리자 로그인·세션 확인·내 정보·비밀번호 바꾸기(docs/api/member.md 1장·A-01, 구조와 이유는 이슈 #47).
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
        /** 잠김·사용 중지·SUPER가 아닌 역할·기간이 지난 임시 비밀번호 — 비밀번호를 견주지 않았고 아무것도 바꾸지 않았다. */
        NOT_ALLOWED
    }

    /** 로그인 결과. 성공이면 세션에 담을 로그인 정보가 있다. */
    public record LoginResult(LoginOutcome outcome, LoginAdmin loginAdmin) {}

    /** 비밀번호 바꾸기 결과의 갈래. */
    public enum PasswordChangeOutcome {
        /** 바꿨다 — 새 판 번호의 로그인 정보가 있다. */
        CHANGED,
        /** 계정 행을 잠근 뒤 보니 이 세션을 더 쓸 수 없다(그 사이 초기화·사용 중지). 비밀번호를 보지 않았다 — 세션을 끝낸다. */
        SESSION_ENDED,
        /** 새 비밀번호가 규칙에 맞지 않는다(이유가 있다). 아무것도 바꾸지 않았다. */
        INVALID_NEW_PASSWORD,
        /** 지금 비밀번호가 틀렸거나(틀린 횟수를 더했다) 잠겨 있다(아무것도 바꾸지 않았다). */
        CURRENT_PASSWORD_MISMATCH
    }

    /** 비밀번호 바꾸기 결과. 바꿨으면 세션에 새로 담을 로그인 정보, 규칙에 어긋났으면 화면에 보일 이유가 있다. */
    public record PasswordChangeResult(PasswordChangeOutcome outcome, LoginAdmin loginAdmin, String reason) {

        /** 로그인 정보도 이유도 없는 결과. */
        static PasswordChangeResult of(PasswordChangeOutcome outcome) {
            return new PasswordChangeResult(outcome, null, null);
        }

        /** 새 비밀번호가 규칙에 맞지 않는다는 결과와 그 이유. */
        static PasswordChangeResult invalid(String reason) {
            return new PasswordChangeResult(PasswordChangeOutcome.INVALID_NEW_PASSWORD, null, reason);
        }
    }

    /** 관리자 API 요청 때 세션의 상태. */
    public enum SessionStatus {
        VALID,
        /** 쓸 수 있지만 임시 비밀번호를 아직 바꾸지 않았다(member.md 1.4). */
        PASSWORD_CHANGE_REQUIRED,
        /** 계정이 없거나·사용 중지거나·SUPER가 아니거나·판 번호가 다르다 — 세션을 끝낸다(member.md 1.5). */
        ENDED
    }

    /**
     * 아이디·비밀번호를 확인하고 결과를 적는다(member.md 1.3). 계정 행을 잠근 채 잠금·상태·임시 비밀번호 기간 확인 → 비밀번호 확인 →
     * 횟수 기록을 한 트랜잭션에서 차례로 한다. 실패해도 예외를 던지지 않고 결과로 돌려준다 — 던지면 트랜잭션이 되돌려져 더한 횟수까지
     * 사라진다. 행 잠금을 3초 안에 얻지 못하면 {@code PessimisticLockingFailureException}이 나고 아무것도 바뀌지 않는다.
     */
    @Transactional
    public LoginResult login(String loginId, String rawPassword) {
        Optional<AdminUser> found = adminUserRepository.findByLoginIdForUpdate(loginId);
        if (found.isEmpty()) {
            return new LoginResult(LoginOutcome.NOT_FOUND, null);
        }
        AdminUser admin = found.get();
        Instant now = clock.instant();
        // 기간이 지난 임시 비밀번호도 잠김·사용 중지처럼 비밀번호를 견주기 전에 거절하고 틀린 횟수를 세지 않는다 — 견준 뒤에 거절하면
        // 맞은 비밀번호(횟수 그대로)와 틀린 비밀번호(횟수 +1)의 처리가 갈려, 지난 임시 비밀번호가 맞았는지 알아낼 길이 생긴다.
        if (admin.isLocked(now) || !admin.canLogin() || admin.isTemporaryPasswordExpired(now)) {
            return new LoginResult(LoginOutcome.NOT_ALLOWED, null);
        }
        if (!passwordEncoder.matches(rawPassword, admin.getPasswordHash())) {
            admin.recordLoginFailure(now);
            return new LoginResult(LoginOutcome.WRONG_PASSWORD, null);
        }
        admin.recordLoginSuccess(now);
        return new LoginResult(LoginOutcome.SUCCESS, admin.toLoginAdmin(now));
    }

    /**
     * 로그인한 관리자가 자기 비밀번호를 바꾼다(member.md A-01 비밀번호 바꾸기, 이슈 #47 2·3). 계정 행을 잠근 채 한 트랜잭션에서 차례로 본다:
     *
     * <ol>
     *   <li>세션의 판 번호와 계정 상태를 다시 견준다. 그 사이 초기화·사용 중지가 끝났으면 비밀번호를 보지 않는다.
     *   <li>새 비밀번호의 길이·글자·아이디와 같음(저장된 비밀번호를 보지 않는 규칙).
     *   <li>잠금과 지금 비밀번호. 틀리면 로그인과 같은 칸에 센다(member.md 1.3).
     *   <li>새 비밀번호가 지금 비밀번호와 같음 — 3보다 먼저 보면 틀린 횟수에 걸리지 않고 지금 비밀번호를 맞혀 볼 수 있다.
     * </ol>
     *
     * <p>실패해도 예외를 던지지 않고 결과로 돌려준다 — 던지면 더한 틀린 횟수까지 되돌려진다. 행 잠금을 3초 안에 얻지 못하면
     * {@code PessimisticLockingFailureException}이 나고 아무것도 바뀌지 않는다.
     */
    @Transactional
    public PasswordChangeResult changePassword(LoginAdmin loginAdmin, String currentPassword, String newPassword) {
        Optional<AdminUser> found = adminUserRepository.findByIdForUpdate(loginAdmin.getId());
        if (found.isEmpty() || !found.get().acceptsSession(loginAdmin.getSessionVersion())) {
            return PasswordChangeResult.of(PasswordChangeOutcome.SESSION_ENDED);
        }
        AdminUser admin = found.get();
        Optional<String> problem = AdminPasswordRule.problem(newPassword, admin.getLoginId());
        if (problem.isPresent()) {
            return PasswordChangeResult.invalid(problem.get());
        }
        Instant now = clock.instant();
        if (admin.isLocked(now)) {
            return PasswordChangeResult.of(PasswordChangeOutcome.CURRENT_PASSWORD_MISMATCH);
        }
        if (!passwordEncoder.matches(currentPassword, admin.getPasswordHash())) {
            admin.recordLoginFailure(now);
            return PasswordChangeResult.of(PasswordChangeOutcome.CURRENT_PASSWORD_MISMATCH);
        }
        if (newPassword.equals(currentPassword)) {
            return PasswordChangeResult.invalid(AdminPasswordRule.SAME_AS_CURRENT);
        }
        admin.changePassword(passwordEncoder.encode(newPassword));
        // 로그인 시각은 이어받는다 — 비밀번호 바꾸기는 다시 로그인하는 것이 아니라서 세션의 절대 수명을 늘리지 않는다(member.md 1.1).
        return new PasswordChangeResult(
                PasswordChangeOutcome.CHANGED, admin.toLoginAdmin(loginAdmin.getLoggedInAt()), null);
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
