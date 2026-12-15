package com.ieumtour.product.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.time.Instant;

/**
 * A-23 예약 목록에 필요한 예약 칸만 읽는 조회용 record. 예약 이메일·요청사항·취소 사유처럼 목록에 쓰지 않는 칸은 읽지 않는다.
 *
 * @param bookerPhone 가리기 전 값 — Service가 가려서 응답에 담는다
 */
public record DepartureReservationRow(
        long id,
        String reservationNo,
        Instant requestedAt,
        String bookerName,
        String bookerPhone,
        int paxAdult,
        int paxChild,
        int paxInfant,
        ReservationStatus status,
        PaymentStatus paymentStatus,
        long totalAmount) {}
