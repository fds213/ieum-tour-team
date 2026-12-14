package com.ieumtour.product.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.time.OffsetDateTime;

/**
 * A-23 출발건 예약 목록의 한 줄(GET /api/admin/departures/{id}/reservations). 취소완료·예약불가도 담는다.
 *
 * @param bookerPhone 가린 값(010-****-5678)
 * @param paidAmount 실제 받은 돈(정정 제외, 추가요금 포함)
 * @param extraPaidAmount 그중 추가요금
 */
public record AdminDepartureReservationItem(
        long id,
        String reservationNo,
        OffsetDateTime requestedAt,
        String bookerName,
        String bookerPhone,
        int paxAdult,
        int paxChild,
        int paxInfant,
        ReservationStatus status,
        PaymentStatus paymentStatus,
        long totalAmount,
        long paidAmount,
        long extraPaidAmount) {}
