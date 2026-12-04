package com.ieumtour.member.dto;

import com.ieumtour.member.entity.AdminRole;
import com.ieumtour.member.entity.AdminUser;

/** {@code GET /api/admin/me}의 응답 (member.md A-01 내 정보). 비밀번호 해시는 담지 않는다. */
public record AdminMe(long id, String loginId, String name, AdminRole role, boolean passwordChangeRequired) {

    /** 계정 행에서 만든다. */
    public static AdminMe from(AdminUser admin) {
        return new AdminMe(
                admin.getId(), admin.getLoginId(), admin.getName(), admin.getRole(), admin.isPasswordChangeRequired());
    }
}
