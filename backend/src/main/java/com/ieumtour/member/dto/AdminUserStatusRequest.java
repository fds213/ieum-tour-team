package com.ieumtour.member.dto;

import com.ieumtour.member.entity.AdminStatus;
import jakarta.validation.constraints.NotNull;

/** {@code PATCH /api/admin/admin-users/{id}/status}의 요청 (member.md A-47 사용 중지·다시 사용). */
public record AdminUserStatusRequest(@NotNull(message = "바꿀 상태를 골라 주세요.") AdminStatus status) {}
