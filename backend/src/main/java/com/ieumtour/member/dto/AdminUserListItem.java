package com.ieumtour.member.dto;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.member.entity.AdminRole;
import com.ieumtour.member.entity.AdminStatus;
import com.ieumtour.member.entity.AdminUser;
import java.time.Instant;
import java.time.OffsetDateTime;

/**
 * 관리자 계정 목록의 한 줄 (member.md A-47 관리자 계정 목록). 비밀번호 해시는 담지 않는다.
 *
 * @param lockedUntil 잠겨 있으면 풀리는 시각. 잠기지 않았거나 이미 풀렸으면 {@code null}
 * @param lastLoginAt 한 번도 로그인하지 않았으면 {@code null}
 */
public record AdminUserListItem(
        long id,
        String loginId,
        String name,
        AdminRole role,
        AdminStatus status,
        OffsetDateTime lockedUntil,
        boolean passwordChangeRequired,
        OffsetDateTime lastLoginAt,
        OffsetDateTime createdAt) {

    /** 계정 행에서 만든다. 잠김은 지금 시각으로 가린다. */
    public static AdminUserListItem from(AdminUser admin, Instant now) {
        return new AdminUserListItem(
                admin.getId(),
                admin.getLoginId(),
                admin.getName(),
                admin.getRole(),
                admin.getStatus(),
                admin.isLocked(now) ? KoreaTime.toApi(admin.getLockedUntil()) : null,
                admin.isPasswordChangeRequired(),
                KoreaTime.toApi(admin.getLastLoginAt()),
                KoreaTime.toApi(admin.getCreatedAt()));
    }
}
