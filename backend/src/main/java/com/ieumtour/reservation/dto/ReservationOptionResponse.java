package com.ieumtour.reservation.dto;

/** 예약 상세에 표시할 신청 당시 옵션과 합계. */
public record ReservationOptionResponse(String name, int qty, long price, long amount) {}
