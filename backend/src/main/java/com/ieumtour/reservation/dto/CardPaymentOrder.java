package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.Payment;
import java.time.OffsetDateTime;

public record CardPaymentOrder(String orderId, String orderName, Payment.Type paymentType,
                               long amount, OffsetDateTime expiresAt, String clientKey) {
    /** 진단 메시지에 주문번호와 결제창 키를 남기지 않는다. */
    @Override
    public String toString() {
        return "CardPaymentOrder";
    }
}
