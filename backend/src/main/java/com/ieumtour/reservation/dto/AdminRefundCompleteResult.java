package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.RefundStatus;
import java.time.OffsetDateTime;

/** 이체 완료 기록 결과. */
public record AdminRefundCompleteResult(
        long id, RefundStatus status, OffsetDateTime refundedAt, PaymentStatus paymentStatus
) {}
