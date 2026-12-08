package com.ieumtour.member.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.dto.AdminUserListItem;
import com.ieumtour.member.dto.AdminUserTemporaryPassword;
import com.ieumtour.member.entity.AdminStatus;
import com.ieumtour.member.entity.AdminUser;
import com.ieumtour.member.repository.AdminUserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 계정 관리(docs/api/member.md A-47 — 목록·추가·비밀번호 초기화·사용 중지/다시 사용, 구조와 이유는 이슈 #47 3).
 *
 * <ul>
 *   <li>쓰는 일은 모두 트랜잭션의 첫 조회 하나로 필요한 행 — 요청한 관리자와 대상, 사용 중지면 사용 중인 계정 전체 — 을 번호 순으로 한
 *       번에 잠근 뒤, 요청한 관리자를 다시 본다. 같은 계정의 로그인·비밀번호 바꾸기도 그 행을 잠그므로 모두 차례로 돈다.
 *   <li>행 잠금을 3초 안에 얻지 못하면 {@code PessimisticLockingFailureException}이 나고 아무것도 바뀌지 않는다 — 컨트롤러가 409로 바꾼다.
 *   <li>로그인과 달리 실패할 때 DB에 남길 것이 없다. 그래서 실패는 업무 예외로 던져 트랜잭션을 되돌린다.
 *   <li>사용 중지·비밀번호 초기화는 대상의 판 번호를 올린다. 대상의 세션은 다음 관리자 API 요청에서 세션 확인 필터가 끝낸다(member.md 1.5).
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AdminUserService {

    private final AdminUserRepository adminUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    /** 모든 계정(사용 중지 포함)을 처음 만든 순서로 돌려준다(A-47 목록). */
    @Transactional(readOnly = true)
    public List<AdminUserListItem> list() {
        Instant now = clock.instant();
        return adminUserRepository.findAllByOrderByIdAsc().stream()
                .map(admin -> AdminUserListItem.from(admin, now))
                .toList();
    }

    /**
     * 계정을 추가하고 임시 비밀번호를 돌려준다(A-47 계정 추가). 아이디·이름은 요청에서 앞뒤 빈칸을 지우고 규칙을 본 값이다. 요청한 관리자의
     * 행을 잠가 다시 본 뒤 아이디가 겹치는지 본다. 같은 아이디를 두 관리자가 동시에 추가하면 늦은 쪽은 아이디의 고유 제약에 걸려
     * {@code DataIntegrityViolationException}이 난다 — 컨트롤러가 {@link #loginIdExists}로 다시 보고 409로 바꾼다. 늦은 쪽의 INSERT가
     * 앞 트랜잭션의 끝을 기다리는 데에는 3초 상한이 걸리지 않는다(잠금 힌트는 잠금 조회 동안만 듣는다 — {@code AdminUserRepository}).
     */
    @Transactional
    public AdminUserTemporaryPassword create(LoginAdmin requester, String loginId, String name) {
        // 임시 비밀번호의 24시간은 만든 때부터 센다 — 해시 계산·행 잠금 대기 뒤의 시각을 쓰면 그만큼 늘어난다.
        Instant issuedAt = clock.instant();
        String temporaryPassword = AdminTemporaryPassword.generate();
        String temporaryPasswordHash = passwordEncoder.encode(temporaryPassword);
        checkRequester(adminUserRepository.findByIdForUpdate(requester.getId()), requester, false);
        if (adminUserRepository.existsByLoginId(loginId)) {
            throw new BusinessException(MemberErrorCode.ADMIN_USER_LOGIN_ID_DUPLICATE);
        }
        AdminUser created = adminUserRepository.save(
                AdminUser.create(loginId, name, temporaryPasswordHash, requester.getId(), issuedAt));
        return new AdminUserTemporaryPassword(created.getId(), created.getLoginId(), temporaryPassword);
    }

    /** 이 아이디의 계정이 있는가 — 계정 추가가 고유 제약에 걸렸을 때, 그 사이 같은 아이디가 생긴 것인지 컨트롤러가 다시 본다. */
    @Transactional(readOnly = true)
    public boolean loginIdExists(String loginId) {
        return adminUserRepository.existsByLoginId(loginId);
    }

    /**
     * 다른 관리자의 비밀번호를 초기화하고 새 임시 비밀번호를 돌려준다(A-47 비밀번호 초기화). 사용 중지된 계정도 된다. 판 번호를 올리므로
     * 그 관리자가 로그인해 있으면 그 세션은 끝난다.
     */
    @Transactional
    public AdminUserTemporaryPassword resetPassword(LoginAdmin requester, Long targetId) {
        rejectSelf(requester, targetId);
        Instant issuedAt = clock.instant();
        String temporaryPassword = AdminTemporaryPassword.generate();
        String temporaryPasswordHash = passwordEncoder.encode(temporaryPassword);
        List<AdminUser> locked = adminUserRepository.findAllByIdForUpdate(List.of(requester.getId(), targetId));
        checkRequester(find(locked, requester.getId()), requester, false);
        AdminUser target = find(locked, targetId)
                .orElseThrow(() -> new BusinessException(MemberErrorCode.ADMIN_USER_NOT_FOUND));
        target.resetPassword(temporaryPasswordHash, requester.getId(), issuedAt);
        return new AdminUserTemporaryPassword(target.getId(), target.getLoginId(), temporaryPassword);
    }

    /**
     * 다른 관리자 계정을 사용 중지하거나 다시 사용으로 바꾼다(A-47 사용 중지·다시 사용). 이미 그 상태면 아무것도 바꾸지 않고 성공이다.
     *
     * <p>사용 중지는 사용 중인 SUPER가 0이 되지 않게, 사용 중인 계정 전체를 함께 잠가 바꾸기 직전 상태로 본다. 두 관리자가 동시에 서로를
     * 사용 중지하면 뒤 요청은 앞 요청이 끝날 때까지 행을 기다린 뒤, 자기가 사용 중지된 것을 보고 409다.
     */
    @Transactional
    public void changeStatus(LoginAdmin requester, Long targetId, AdminStatus newStatus) {
        rejectSelf(requester, targetId);
        boolean disabling = newStatus == AdminStatus.DISABLED;
        List<Long> ids = List.of(requester.getId(), targetId);
        List<AdminUser> locked = disabling
                ? adminUserRepository.findAllByIdOrStatusForUpdate(ids, AdminStatus.ACTIVE)
                : adminUserRepository.findAllByIdForUpdate(ids);
        checkRequester(find(locked, requester.getId()), requester, disabling);
        AdminUser target = find(locked, targetId)
                .orElseThrow(() -> new BusinessException(MemberErrorCode.ADMIN_USER_NOT_FOUND));
        if (disabling && target.canLogin() && !otherSuperRemains(locked, target)) {
            throw new BusinessException(MemberErrorCode.ADMIN_USER_LAST_ACTIVE);
        }
        target.changeStatus(newStatus, requester.getId());
    }

    /** 자기 계정은 계정 관리로 바꾸지 않는다(409). 자기 비밀번호는 비밀번호 바꾸기로 바꾼다. */
    private static void rejectSelf(LoginAdmin requester, Long targetId) {
        if (requester.getId().equals(targetId)) {
            throw new BusinessException(MemberErrorCode.ADMIN_USER_SELF_CHANGE);
        }
    }

    /**
     * 잠가 읽은 행으로 요청한 관리자를 다시 본다(이슈 #47 3). 세션 확인 필터를 지난 뒤 행을 기다리는 사이 다른 관리자가 이 관리자를 바꿨을
     * 수 있다. 사용 중지 요청인데 요청한 관리자가 사용 중지됐으면 409(서로 사용 중지한 뒤 요청), 그 밖에 이 세션을 더 쓸 수 없으면 —
     * 사용 중지·판 번호가 바뀜(그 사이 초기화)·SUPER가 아님 — 401이다. 판 번호가 맞아도 임시 비밀번호를 아직 바꾸지 않았으면 403이다 —
     * 컨트롤러가 세션에 저장된 더 새 로그인 정보로 다시 할 때, 그 정보가 초기화 뒤 임시 비밀번호로 다시 로그인한 것일 수 있다(member.md 1.4).
     */
    private static void checkRequester(Optional<AdminUser> row, LoginAdmin requester, boolean disabling) {
        if (disabling && row.isPresent() && row.get().getStatus() == AdminStatus.DISABLED) {
            throw new BusinessException(MemberErrorCode.ADMIN_USER_LAST_ACTIVE);
        }
        if (row.isEmpty() || !row.get().acceptsSession(requester.getSessionVersion())) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
        if (row.get().isPasswordChangeRequired()) {
            throw new BusinessException(CommonErrorCode.ADMIN_PASSWORD_CHANGE_REQUIRED);
        }
    }

    /**
     * 대상을 빼고도 사용 중인 SUPER(로그인할 수 있는 계정)가 남는가. 잠근 행에 사용 중인 계정 전체가 있다. 지금(MVP)은 요청한 관리자가
     * 바로 앞에서 사용 중인 SUPER로 확인됐으므로 늘 남는다 — 역할을 나눌 때(A-48)를 위해 명세대로 센다.
     */
    private static boolean otherSuperRemains(List<AdminUser> locked, AdminUser target) {
        return locked.stream().anyMatch(admin -> admin != target && admin.canLogin());
    }

    /** 잠가 읽은 행에서 이 번호의 계정. */
    private static Optional<AdminUser> find(List<AdminUser> locked, Long id) {
        return locked.stream().filter(admin -> admin.getId().equals(id)).findFirst();
    }
}
