package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.RefundStatus;
import java.time.OffsetDateTime;
import java.util.List;

/** 환불 목록(A-35)의 한 줄. 계좌 정보는 싣지 않는다. */
public record AdminRefundSummary(
        long id, long reservationId, String reservationNo, Refund.ReasonType reasonType, long paidTotal,
        long cancelFee, long refundAmount, RefundStatus status, OffsetDateTime refundedAt,
        PaymentMethod paymentMethod, List<AdminCardCancellation> cardCancellations
) {}
