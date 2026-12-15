package com.ieumtour.content.dto;

import static com.ieumtour.common.exception.BusinessException.invalidField;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** FAQ 수정에 필요한 편집값과 수정 전 시각. */
public record AdminFaqUpdateRequest(AdminFaqSaveRequest values, Instant updatedAt) {

    /** 등록과 같은 편집값에 시간대가 포함된 수정 시각을 읽는다. */
    public static AdminFaqUpdateRequest read(JsonNode body) {
        AdminFaqSaveRequest values = AdminFaqSaveRequest.read(body);
        JsonNode timestamp = body.path("updatedAt");
        return new AdminFaqUpdateRequest(values, readUpdatedAt(timestamp.isString() ? timestamp.stringValue() : null));
    }

    /** 수정·삭제에서 시간대가 포함된 조회 당시의 수정 시각을 읽는다. */
    public static Instant readUpdatedAt(String timestamp) {
        if (timestamp != null) {
            try {
                return OffsetDateTime.parse(timestamp).toInstant();
            } catch (DateTimeParseException ignored) {
                // 시간대가 포함되지 않거나 날짜·시각이 잘못되면 같은 칸 오류를 반환한다.
            }
        }
        throw invalidField("updatedAt", "시간대가 포함된 수정 시각을 보내 주세요.");
    }
}
