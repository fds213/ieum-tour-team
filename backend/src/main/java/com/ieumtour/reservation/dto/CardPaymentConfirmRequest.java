package com.ieumtour.reservation.dto;

import com.fasterxml.jackson.annotation.JsonCreator;
import tools.jackson.databind.JsonNode;

public record CardPaymentConfirmRequest(String paymentKey, long amount) {
    /** 숫자를 문자열로 바꾸거나 소수점 아래를 버리기 전에 원래 입력을 확인한다. */
    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    static CardPaymentConfirmRequest read(JsonNode body) {
        var key = body.path("paymentKey");
        var amount = body.path("amount");
        if (!key.isString() || !key.stringValue().matches("(?U)[^\\s\\x00\\p{Cs}]{1,200}")
                || !amount.isIntegralNumber() || !amount.canConvertToLong() || amount.longValue() < 100) {
            throw new IllegalArgumentException("카드 결제 식별값과 금액을 확인해 주세요.");
        }
        return new CardPaymentConfirmRequest(key.stringValue(), amount.longValue());
    }

    /** 결제 식별값은 출력하지 않는다. */
    @Override
    public String toString() {
        return "CardPaymentConfirmRequest";
    }
}
