package com.ieumtour.reservation.dto;

import java.time.OffsetDateTime;

/** 예약 신청(C-10 → C-11)과 비회원 조회 확인(C-12)의 응답. 고객 API라 순번 id 대신 예약번호와 조회 확인 토큰을 돌려준다(reservation.md C-10·C-12) */
public record ReservationCreated(String reservationNo, String accessToken, OffsetDateTime accessExpiresAt) { }
