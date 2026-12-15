package com.ieumtour.reservation.dto;

/** 행사취소 한 번으로 새로 취소한 예약 수와 새로 만든 환불 대기 건수. */
public record ReservationDepartureCancelResult(int cancelledReservationCount, int pendingRefundCount) {}
