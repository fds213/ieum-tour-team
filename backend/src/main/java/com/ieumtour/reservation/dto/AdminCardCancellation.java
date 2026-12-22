package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.CardCancellation;
import com.ieumtour.reservation.entity.Payment;
import java.time.OffsetDateTime;

/** 관리자에게 보여 줄 카드 취소 한 건. 결제 식별값과 취소 거래번호는 싣지 않는다. */
public record AdminCardCancellation(
        Payment.Type paymentType, long amount, CardCancellation.Status status, OffsetDateTime canceledAt, String resultCode
) {}
