package com.ieumtour.member.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

/**
 * {@code PUT /api/admin/me/password}의 요청 (member.md A-01 비밀번호 바꾸기). 새 비밀번호의 규칙(길이·글자·아이디·지금과 같음)은
 * 명세의 확인 순서대로 서비스가 본다 — 여기서는 칸이 있는지만 본다. 빈 지금 비밀번호는 틀린 횟수로 세지 않고 400이다.
 *
 * <p>{@code toString}은 비밀번호를 내보내지 않는다(로그에 남지 않게).
 */
public record AdminPasswordChangeRequest(
        @NotEmpty(message = "지금 비밀번호를 입력해 주세요.") String currentPassword,
        @NotNull(message = "새 비밀번호를 입력해 주세요.") String newPassword) {

    /** 비밀번호를 가린다. */
    @Override
    public String toString() {
        return "AdminPasswordChangeRequest[currentPassword=****, newPassword=****]";
    }
}
