package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import java.time.OffsetDateTime;

public record AdminPaymentResult(
        long id, long reservationId, OffsetDateTime voidedAt,
        long paidAmount,
        long balanceAmount,
        PaymentStatus paymentStatus
) {}
