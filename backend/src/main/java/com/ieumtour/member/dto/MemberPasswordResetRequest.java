package com.ieumtour.member.dto;

import com.ieumtour.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import tools.jackson.databind.JsonNode;

public record MemberPasswordResetRequest(String email, String phone, String newPassword) {
    /** 세 칸 모두 문자열만 받고 가입 때와 같이 휴대폰 구분 문자를 지운다. */
    public static MemberPasswordResetRequest from(JsonNode body) {
        String phone = text(body, "phone").replaceAll("[\\s-]", "");
        if (!phone.matches("010[0-9]{8}")) {
            throw BusinessException.invalidField("phone", "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.");
        }
        return new MemberPasswordResetRequest(text(body, "email"), phone, text(body, "newPassword"));
    }

    /** 숫자나 깨진 문자열을 다른 값으로 바꾸지 않는다. */
    private static String text(JsonNode body, String field) {
        var value = body.path(field);
        if (!value.isString() || !StandardCharsets.UTF_8.newEncoder().canEncode(value.stringValue())) {
            throw BusinessException.invalidField(field, "문자열로 입력해 주세요.");
        }
        return value.stringValue();
    }

    /** 진단 로그에 비밀번호와 개인정보를 남기지 않는다. */
    @Override
    public String toString() {
        return "MemberPasswordResetRequest[****]";
    }
}
