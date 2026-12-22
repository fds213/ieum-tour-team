package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.RefundStatus;
import java.time.OffsetDateTime;
import java.util.List;

public record AdminCardRefundResult(long id, RefundStatus status, OffsetDateTime refundedAt,
        PaymentStatus paymentStatus, List<AdminCardCancellation> cardCancellations) {}
