package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.ReservationStatus;

/** 직접 취소·거절 결과. 환불액이 0원이면 환불 행이 없어 {@code id}·{@code status}가 null이다. */
public record AdminRefundCreateResult(
        Long id, RefundStatus status, long reservationId, ReservationStatus reservationStatus,
        PaymentStatus paymentStatus, long refundAmount
) {}
