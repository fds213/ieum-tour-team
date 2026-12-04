package com.ieumtour.member.dto;

import com.ieumtour.member.entity.AdminStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * {@code PATCH /api/admin/admin-users/{id}/status}의 요청 (member.md A-47 사용 중지·다시 사용). 상태는 코드 글자로만 받는다 — enum으로
 * 바로 받으면 JSON 기본 설정이 숫자({@code 1})와 숫자 글자({@code "1"})를 enum 순번으로 읽어 {@code DISABLED}가 된다.
 */
public record AdminUserStatusRequest(
        @NotNull(message = "바꿀 상태를 골라 주세요.")
        @Pattern(regexp = "ACTIVE|DISABLED", message = "상태는 ACTIVE·DISABLED 가운데 하나입니다.")
        String status) {

    /** 검사를 지난 상태 코드. */
    public AdminStatus toStatus() {
        return AdminStatus.valueOf(status);
    }
}
