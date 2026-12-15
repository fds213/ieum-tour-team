package com.ieumtour.content.dto;

import static com.ieumtour.common.exception.BusinessException.invalidField;

import tools.jackson.databind.JsonNode;

/** FAQ 등록과 수정에서 공통으로 받는 편집값. */
public record AdminFaqSaveRequest(String category, String question, String answerHtml, boolean visible) {

    /** JSON의 필수 칸과 원래 타입을 확인한다. */
    public static AdminFaqSaveRequest read(JsonNode body) {
        if (!body.isObject()) {
            throw invalidField("body", "FAQ 정보를 JSON 객체로 보내 주세요.");
        }
        String category = boundedText(body, "category", "분류", 50);
        String question = boundedText(body, "question", "질문", 300);
        String answer = text(body, "answerHtml");
        JsonNode visible = body.path("visible");
        if (!visible.isBoolean()) {
            throw invalidField("visible", "참 또는 거짓을 선택해 주세요.");
        }
        return new AdminFaqSaveRequest(category, question, answer, visible.booleanValue());
    }

    /** 분류와 질문은 앞뒤 공백을 뺀 글자 수로 검사한다. */
    private static String boundedText(JsonNode body, String field, String label, int max) {
        String value = text(body, field).replaceAll("(?U)^\\s+|(?<!\\s)\\s+$", "");
        if (value.isEmpty() || value.codePointCount(0, value.length()) > max) {
            throw invalidField(field, label + "을(를) 1~" + max + "자로 입력해 주세요.");
        }
        return value;
    }

    /** 필수 문자열의 타입을 지키고 PostgreSQL에서 저장할 수 없는 널 문자를 거른다. */
    private static String text(JsonNode body, String field) {
        JsonNode value = body.path(field);
        if (!value.isString() || value.stringValue().indexOf('\0') >= 0) {
            throw invalidField(field, "문자열로 입력해 주세요.");
        }
        return value.stringValue();
    }
}
