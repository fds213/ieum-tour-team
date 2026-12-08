package com.ieumtour.member.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import com.ieumtour.common.security.LoginAdmin;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

/**
 * 관리자 계정 {@code admin_user} (erd.md 3.21, 스크립트 db/03_admin_account.sql). 로그인 규칙은 docs/api/member.md 1장, 계정 관리는
 * A-47이다.
 *
 * <p>{@code @DynamicUpdate}: 바뀐 칸만 UPDATE 한다. 로그인 기록(틀린 횟수 등)을 쓸 때 비밀번호 해시까지 SQL 값으로 보내면,
 * SQL 값 로그를 켰을 때 해시가 로그에 남는다.
 */
@Entity
@Table(name = "admin_user")
@DynamicUpdate
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminUser extends BaseTimeEntity {

    /** 틀린 횟수가 이만큼 되면 잠근다 [가정](member.md 1.3). */
    static final int MAX_FAILED_LOGINS = 5;

    /** 잠그는 시간 [가정](member.md 1.3). */
    static final Duration LOCK_DURATION = Duration.ofMinutes(10);

    /** 임시 비밀번호를 로그인에 쓸 수 있는 기간(member.md 1.4). */
    static final Duration TEMPORARY_PASSWORD_LIFETIME = Duration.ofHours(24);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "login_id")
    private String loginId;

    /** BCrypt 해시. 응답·세션·로그에 내보내지 않는다. */
    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "name")
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "role")
    private AdminRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private AdminStatus status;

    /** 임시 비밀번호면 참. 바꾸기 전에는 허용한 관리자 API 셋 밖이 막힌다(member.md 1.4). */
    @Column(name = "password_change_required")
    private boolean passwordChangeRequired;

    /**
     * 임시 비밀번호의 기간이 끝나는 시각 — 이 시각부터 로그인할 수 없다(member.md 1.4). 임시 비밀번호가 아니면 비어 있다. 임시 비밀번호인데 비어 있으면
     * 지난 것으로 본다 — {@link #isTemporaryPasswordExpired}.
     */
    @Column(name = "temporary_password_expires_at")
    private Instant temporaryPasswordExpiresAt;

    @Column(name = "failed_login_count")
    private int failedLoginCount;

    /** 잠금이 풀리는 시각. 비었거나 지났으면 잠기지 않았다. */
    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** 세션 판 번호. 다르면 그 세션을 끝낸다(member.md 1.5). */
    @Column(name = "session_version")
    private int sessionVersion;

    /** 이 계정을 추가한 관리자의 번호(erd.md 0.2). 맨 처음 계정은 비어 있다. */
    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    /**
     * 이 계정을 마지막으로 바꾼 관리자의 번호(erd.md 0.2). 관리자가 계정을 바꾼 때만 넣는다 — 자기 비밀번호 바꾸기는 자기 번호다.
     * 로그인 성공·실패 기록은 바꾸지 않는다(이슈 #47 5).
     */
    @Column(name = "updated_by")
    private Long updatedBy;

    /**
     * 새 관리자 계정(member.md A-47 계정 추가): 역할 SUPER(1.2), 사용 중, 임시 비밀번호라 바꾸기 전 상태이고 지금부터 24시간 쓸 수
     * 있다(1.4). 추가한 관리자가 작성자·수정자다.
     */
    public static AdminUser create(
            String loginId, String name, String temporaryPasswordHash, Long createdBy, Instant now) {
        AdminUser admin = new AdminUser();
        admin.loginId = loginId;
        admin.name = name;
        admin.passwordHash = temporaryPasswordHash;
        admin.role = AdminRole.SUPER;
        admin.status = AdminStatus.ACTIVE;
        admin.passwordChangeRequired = true;
        admin.temporaryPasswordExpiresAt = now.plus(TEMPORARY_PASSWORD_LIFETIME);
        admin.createdBy = createdBy;
        admin.updatedBy = createdBy;
        return admin;
    }

    /** 지금 잠겨 있는가 — 풀리는 시각이 지금보다 뒤다. */
    public boolean isLocked(Instant now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /**
     * 임시 비밀번호의 기간이 지났는가(member.md 1.4) — 임시 비밀번호이고, 끝나는 시각이 비었거나 지금이 그 시각과 같거나 뒤다. 임시
     * 비밀번호가 아니면 늘 거짓이다. 로그인만 이것을 본다 — 기간 안에 로그인한 세션은 끊지 않는다.
     */
    public boolean isTemporaryPasswordExpired(Instant now) {
        return passwordChangeRequired
                && (temporaryPasswordExpiresAt == null || !now.isBefore(temporaryPasswordExpiresAt));
    }

    /** 로그인할 수 있는 계정인가 — 사용 중이고 역할이 SUPER다(member.md 1.2·1.3). 잠금은 {@link #isLocked}로 따로 본다. */
    public boolean canLogin() {
        return status == AdminStatus.ACTIVE && role == AdminRole.SUPER;
    }

    /** 이 판 번호를 가진 세션이 아직 쓸 수 있는가 — 로그인할 수 있는 계정이고 판 번호가 같다(member.md 1.5). */
    public boolean acceptsSession(int sessionVersion) {
        return canLogin() && this.sessionVersion == sessionVersion;
    }

    /** 세션에 담을 로그인 정보 — 지금의 판 번호와 이 로그인 시각을 담는다(member.md 1.1 절대 수명은 이 시각부터 센다). */
    public LoginAdmin toLoginAdmin(Instant loggedInAt) {
        return new LoginAdmin(id, loginId, name, sessionVersion, loggedInAt);
    }

    /** 로그인 성공을 적는다: 틀린 횟수 0, 잠금 풀기, 마지막 로그인 시각. */
    public void recordLoginSuccess(Instant now) {
        failedLoginCount = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    /** 틀린 비밀번호를 적는다. 5번째면 지금부터 10분 잠그고 횟수를 0으로 되돌린다. 로그인과 비밀번호 바꾸기가 같이 쓴다. */
    public void recordLoginFailure(Instant now) {
        failedLoginCount++;
        if (failedLoginCount >= MAX_FAILED_LOGINS) {
            lockedUntil = now.plus(LOCK_DURATION);
            failedLoginCount = 0;
        }
    }

    /**
     * 자기 비밀번호를 바꾼다(member.md 1.3·1.5): 새 해시, 임시 비밀번호 풀기(끝나는 시각도 비우기), 틀린 횟수 0, 잠금 풀기, 판 번호
     * 1 올리기. 마지막 로그인 시각은 그대로다. 판 번호를 올리므로 이 관리자의 다른 세션은 다음 요청에서 끝난다.
     */
    public void changePassword(String newPasswordHash) {
        passwordHash = newPasswordHash;
        passwordChangeRequired = false;
        temporaryPasswordExpiresAt = null;
        failedLoginCount = 0;
        lockedUntil = null;
        sessionVersion++;
        updatedBy = id;
    }

    /**
     * 다른 관리자가 비밀번호를 초기화한다(member.md A-47 비밀번호 초기화): 임시 비밀번호 해시, 바꾸기 전 상태, 지금부터 24시간 쓸 수
     * 있음(1.4), 틀린 횟수 0, 잠금 풀기, 판 번호 1 올리기. 판 번호를 올리므로 이 관리자의 세션은 다음 요청에서 끝난다(1.5).
     */
    public void resetPassword(String temporaryPasswordHash, Long changedBy, Instant now) {
        passwordHash = temporaryPasswordHash;
        passwordChangeRequired = true;
        temporaryPasswordExpiresAt = now.plus(TEMPORARY_PASSWORD_LIFETIME);
        failedLoginCount = 0;
        lockedUntil = null;
        sessionVersion++;
        updatedBy = changedBy;
    }

    /**
     * 다른 관리자가 상태를 바꾼다(member.md A-47 사용 중지·다시 사용). 사용 중지면 판 번호를 1 올려 이 관리자의 세션을 끝낸다. 다시
     * 사용은 판 번호를 그대로 두어 예전 세션이 살아나지 않는다(1.5). 틀린 횟수·잠금·비밀번호는 그대로다. 이미 그 상태면 아무것도 바꾸지 않는다.
     */
    public void changeStatus(AdminStatus newStatus, Long changedBy) {
        if (status == newStatus) {
            return;
        }
        status = newStatus;
        if (newStatus == AdminStatus.DISABLED) {
            sessionVersion++;
        }
        updatedBy = changedBy;
    }
}
