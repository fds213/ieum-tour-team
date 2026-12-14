package com.ieumtour.reservation.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.JsonNode;

public record AdminReservationStatusRequest(
        @NotNull ReservationStatus fromStatus, PaymentStatus fromPaymentStatus,
        @NotNull ReservationStatus status, @NotBlank @Size(max = 500) String reason) {

    /** 숫자가 enum 선언 순서로 해석되지 않게 명세의 코드 이름만 받는다. */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public static AdminReservationStatusRequest read(JsonNode body) {
        String reason = text(body.path("reason"));
        return new AdminReservationStatusRequest(
                code(body.path("fromStatus"), ReservationStatus.class),
                code(body.path("fromPaymentStatus"), PaymentStatus.class),
                code(body.path("status"), ReservationStatus.class),
                reason == null ? null : reason.replace('\u00a0', ' ').strip());
    }

    /** 누락된 상태는 필수 여부를 따로 검사한다. */
    private static <T extends Enum<T>> T code(JsonNode node, Class<T> type) {
        String name = text(node);
        return name == null ? null : Enum.valueOf(type, name);
    }

    /** 빠진 값은 필수 여부에 따라 검사하고, 숫자·객체와 DB에 넣을 수 없는 널 문자는 거절한다. */
    private static String text(JsonNode value) {
        if (value.isMissingNode() || value.isNull()) return null;
        if (!value.isString() || value.stringValue().contains("\0")) {
            throw new IllegalArgumentException("문자열로 입력해 주세요.");
        }
        return value.stringValue();
    }
}
