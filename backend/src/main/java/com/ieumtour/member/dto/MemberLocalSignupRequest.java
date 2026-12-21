package com.ieumtour.member.dto;

import com.ieumtour.common.exception.BusinessException;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.util.StdConverter;

public record MemberLocalSignupRequest(
        @JsonDeserialize(converter = StringInput.class) String email,
        JsonNode password,
        @JsonDeserialize(converter = StringInput.class)
        @NotBlank @Size(max = 50)
        @Pattern(regexp = "[^\\p{Cc}\\p{Zl}\\p{Zp}\\p{Cs}]*", message = "이름에 줄바꿈 같은 제어 문자는 쓸 수 없습니다.") String name,
        @JsonDeserialize(converter = StringInput.class)
        @NotNull @Pattern(regexp = "010[0-9]{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String phone,
        @NotEmpty List<JsonNode> agreedTermIds) {

    public static class StringInput extends StdConverter<JsonNode, String> {
        /** 문자열이 아니면 값을 비워 각 칸의 필수 입력 검사에서 거절한다. */
        @Override
        public String convert(JsonNode value) {
            return value.isString() ? value.stringValue() : null;
        }
    }

    /** 이름 양끝에서 줄바꿈 없는 공백까지 지우고 휴대폰 구분 문자를 지운다. */
    public MemberLocalSignupRequest {
        name = name == null ? null : name.replaceAll("(?U)^\\s+|(?<!\\s)\\s+$", "");
        phone = phone == null ? null : phone.replaceAll("[\\s-]", "");
    }

    /** JSON 숫자나 UTF-8로 바꾸면 다른 글자가 되는 깨진 문자열을 비밀번호로 저장하지 않는다. */
    public String passwordText() {
        if (password == null || !password.isString() || !StandardCharsets.UTF_8.newEncoder().canEncode(password.stringValue())) {
            throw BusinessException.invalidField("password", "비밀번호를 문자열로 입력해 주세요.");
        }
        return password.stringValue();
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

    /** 요청을 출력해도 비밀번호와 개인정보를 남기지 않는다. */
    @Override
    public String toString() {
        return "MemberLocalSignupRequest[****]";
    }
}
