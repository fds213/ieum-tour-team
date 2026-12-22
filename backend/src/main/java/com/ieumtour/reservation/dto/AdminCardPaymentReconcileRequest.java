package com.ieumtour.reservation.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record AdminCardPaymentReconcileRequest(@NotNull Action action,
        @NotBlank @Size(max = 500) @Pattern(regexp = "[^\\x00]*") String reason) {
    public enum Action { CHECK, CLOSE_NOT_FOUND, CANCEL_UNMATCHED }

    /** 숫자 1이나 문자열 "1"이 종결 요청으로 읽히지 않도록 이름만 받는다. */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static AdminCardPaymentReconcileRequest read(JsonNode body) {
        var action = body.path("action");
        var reason = body.path("reason");
        if (!action.isString() || !reason.isString()) {
            throw new IllegalArgumentException("조회 동작과 사유를 문자열로 입력해 주세요.");
        }
        return new AdminCardPaymentReconcileRequest(Action.valueOf(action.stringValue()), reason.stringValue());
    }

    /** 앞뒤 공백을 지운 뒤 사유의 길이를 검사한다. */
    public AdminCardPaymentReconcileRequest {
        reason = reason == null ? null : reason.replace('\u00a0', ' ').strip();
    }
}
