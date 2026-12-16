package com.ieumtour.member.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record MemberSignupRequest(
        @NotBlank String signupId,
        @NotBlank @Size(max = 50) @Pattern(regexp = "[^\\x00]*") String name,
        @NotNull @Pattern(regexp = "010[0-9]{8}") String phone,
        @NotEmpty List<@NotNull @Positive Long> agreedTermIds) {

    /** 이름은 앞뒤 공백만, 휴대폰은 예약 신청과 같은 구분 문자를 지운다. */
    public MemberSignupRequest {
        name = name == null ? null : name.strip();
        phone = phone == null ? null : phone.replaceAll("[\\s-]", "");
    }
}
