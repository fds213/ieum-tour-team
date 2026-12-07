package com.ieumtour.member.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * {@code POST /api/admin/admin-users}의 요청 (member.md A-47 계정 추가). 앞뒤 빈칸을 지운 뒤 규칙을 본다 — 규칙은 [가정]이다.
 *
 * @param loginId 영문 소문자로 시작하고, 영문 소문자·숫자·{@code _}·{@code -}로 4–30자
 * @param name 1–30자. 줄바꿈·NUL 같은 제어 문자(유니코드 제어 문자와 줄·문단 구분 문자)는 받지 않는다(NUL은 DB가 저장하지 못한다)
 */
public record AdminUserCreateRequest(
        @NotNull(message = "아이디를 입력해 주세요.")
        @Pattern(regexp = "[a-z][a-z0-9_-]{3,29}", message = "영문 소문자로 시작하고, 영문 소문자·숫자·_·-로 4–30자를 입력해 주세요.")
        String loginId,
        @NotEmpty(message = "이름을 입력해 주세요.")
        @Size(max = 30, message = "이름은 30자 이하로 입력해 주세요.")
        @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.")
        String name) {

    /** 앞뒤 빈칸을 지운다. 규칙은 지운 값으로 본다. */
    public AdminUserCreateRequest {
        loginId = loginId == null ? null : loginId.strip();
        name = name == null ? null : name.strip();
    }
}
