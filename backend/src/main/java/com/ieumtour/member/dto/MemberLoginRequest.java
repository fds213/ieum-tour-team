package com.ieumtour.member.dto;

import com.ieumtour.common.exception.BusinessException;
import tools.jackson.databind.JsonNode;

public record MemberLoginRequest(String email, String password) {
    /** 숫자나 참·거짓은 문자열로 바꾸지 않고, 비밀번호의 공백은 그대로 둔다. */
    public static MemberLoginRequest from(JsonNode body) {
        return new MemberLoginRequest(required(body, "email"), required(body, "password"));
    }

    /** 거절한 입력값은 예외에 싣지 않는다. */
    private static String required(JsonNode body, String field) {
        var value = body.path(field);
        String text = value.isString() ? value.stringValue() : "";
        if (field.equals("email") ? text.isBlank() : text.isEmpty()) {
            throw BusinessException.invalidField(field, "값을 입력해 주세요.");
        }
        return text;
    }

    /** 진단 로그에 이메일과 비밀번호가 남지 않게 한다. */
    @Override
    public String toString() {
        return "MemberLoginRequest[****]";
    }
}
