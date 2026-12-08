package com.ieumtour.reservation.dto;

import java.time.OffsetDateTime;

/** 예약 신청 응답(C-10 → C-11). 고객 API라 순번 id 대신 예약번호와 조회 확인 토큰을 돌려준다(reservation.md C-10) */
public record ReservationCreated(String reservationNo, String accessToken, OffsetDateTime accessExpiresAt) { }
