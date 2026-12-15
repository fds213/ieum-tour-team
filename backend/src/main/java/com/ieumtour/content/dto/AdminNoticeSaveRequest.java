package com.ieumtour.content.dto;

import static com.ieumtour.common.exception.BusinessException.invalidField;

import tools.jackson.databind.JsonNode;

/** 관리자 공지 등록·수정(A-40)의 편집값. */
public record AdminNoticeSaveRequest(String title, String contentHtml, boolean pinned, boolean visible) {

    /** JSON 값의 타입을 그대로 검사해 문자열을 참·거짓으로 바꾸어 받지 않는다. */
    public static AdminNoticeSaveRequest read(JsonNode body) {
        if (!body.isObject()) {
            throw invalidField("body", "공지 정보를 JSON 객체로 보내 주세요.");
        }
        String title = requiredText(body, "title").replaceAll("(?U)^\\s+|(?<!\\s)\\s+$", "");
        if (title.isEmpty() || title.codePointCount(0, title.length()) > 200) {
            throw invalidField("title", "제목을 1~200자로 입력해 주세요.");
        }
        return new AdminNoticeSaveRequest(title, requiredText(body, "contentHtml"),
                requiredBoolean(body, "pinned"), requiredBoolean(body, "visible"));
    }

    /** 빠졌거나 문자열이 아닌 값과 DB에 저장할 수 없는 널 문자를 거절한다. */
    private static String requiredText(JsonNode body, String field) {
        JsonNode value = body.path(field);
        if (!value.isString() || value.stringValue().indexOf('\0') >= 0) {
            throw invalidField(field, "문자열로 입력해 주세요.");
        }
        return value.stringValue();
    }

    /** 빠졌거나 참·거짓이 아닌 선택값을 거절한다. */
    private static boolean requiredBoolean(JsonNode body, String field) {
        JsonNode value = body.path(field);
        if (!value.isBoolean()) {
            throw invalidField(field, "참 또는 거짓을 선택해 주세요.");
        }
        return value.booleanValue();
    }
}
