package com.ieumtour.reservation.dto;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentStatus;
import java.time.OffsetDateTime;

public record CardPaymentResult(String orderId, CardPaymentAttempt.Status status, Payment.Type paymentType,
                                long amount, OffsetDateTime approvedAt, PaymentStatus paymentStatus) {
    /** 주문의 결과와 지금 예약의 결제상태만 공개한다. */
    public static CardPaymentResult from(CardPaymentAttempt order, PaymentStatus paymentStatus) {
        return new CardPaymentResult(order.getOrderId(), order.getStatus(), order.getPaymentType(),
                order.getAmount(), KoreaTime.toApi(order.getApprovedAt()), paymentStatus);
    }
}
