package com.ieumtour.member.dto;

import com.ieumtour.common.exception.BusinessException;
import jakarta.validation.constraints.*;
import java.util.List;
import tools.jackson.databind.JsonNode;

public record MemberSignupRequest(
        @NotBlank String signupId,
        @NotBlank @Size(max = 50)
        @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}]*", message = "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.") String name,
        @NotNull @Pattern(regexp = "010[0-9]{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String phone,
        @NotEmpty List<JsonNode> agreedTermIds) {

    /** 이름은 앞뒤 공백만, 휴대폰은 예약 신청과 같은 구분 문자를 지운다. */
    public MemberSignupRequest {
        name = name == null ? null : name.strip();
        phone = phone == null ? null : phone.replaceAll("[\\s-]", "");
    }

    /** 소수점 아래를 버려 다른 판에 동의한 것으로 처리하지 않는다. */
    public List<Long> termIds() {
        return agreedTermIds.stream().map(id -> {
            if (id == null || !id.isIntegralNumber() || !id.canConvertToLong()) {
                throw BusinessException.invalidField("agreedTermIds", "약관 판 번호를 확인해 주세요.");
            }
            return id.longValue();
        }).toList();
    }
}
