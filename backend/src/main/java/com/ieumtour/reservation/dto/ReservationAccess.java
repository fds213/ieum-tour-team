package com.ieumtour.reservation.dto;

import java.time.OffsetDateTime;

/** 비회원 예약 조회 확인 응답(C-12). */
public record ReservationAccess(String reservationNo, String accessToken, OffsetDateTime accessExpiresAt) { }
