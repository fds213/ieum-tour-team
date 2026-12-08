package com.ieumtour.reservation.entity;

/** 입금·환불 기록으로 계산하는 결제 상태. */
public enum PaymentStatus {
    UNPAID, DEPOSIT_PAID, PAID, REFUND_PENDING, REFUNDED
}
