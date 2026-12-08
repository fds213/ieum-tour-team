package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** A-30의 예약 한 줄. 휴대폰은 가린 값만 담는다. */
public record AdminReservationListItem(
        long id, String reservationNo, OffsetDateTime requestedAt, String productName, LocalDate departureDate,
        String bookerName, String bookerPhone, int paxAdult, int paxChild, int paxInfant, long totalAmount,
        ReservationStatus status, PaymentStatus paymentStatus, ReservationChannel channel) {}
