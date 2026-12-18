package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationStatus;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/** 내 예약 목록(C-23)에는 예약 순번과 연락처를 보내지 않는다. */
public record MemberReservationItem(
        String reservationNo, String productName, LocalDate departureDate, OffsetDateTime requestedAt,
        ReservationStatus status, PaymentStatus paymentStatus, long totalAmount) {}
