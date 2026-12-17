package com.ieumtour.member.dto;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.entity.PaymentStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;

public record DashboardRequestItem(
        long id, String reservationNo, OffsetDateTime requestedAt, String productName, LocalDate departureDate,
        String bookerName, int paxAdult, int paxChild, int paxInfant, PaymentStatus paymentStatus) {

    /** 미처리 신청 조회에서 읽은 신청 시각을 한국 시각으로 바꾼다. */
    public DashboardRequestItem(long id, String reservationNo, Instant requestedAt, String productName,
            LocalDate departureDate, String bookerName, int paxAdult, int paxChild, int paxInfant,
            PaymentStatus paymentStatus) {
        this(id, reservationNo, KoreaTime.toApi(requestedAt), productName, departureDate, bookerName,
                paxAdult, paxChild, paxInfant, paymentStatus);
    }
}
