package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationStatus;

public record AdminReservationStatusResponse(long id, ReservationStatus status, PaymentStatus paymentStatus) {}
