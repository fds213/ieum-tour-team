package com.ieumtour.reservation.service;

import com.ieumtour.reservation.entity.Reservation;
import java.time.Instant;

/** 커밋 뒤에도 쓸 알림 값만 복사한다. 알림 종류에 따라 금액과 기한은 없을 수 있다. */
record ReservationAlimtalkMessage(
        Type type, String bookerPhone, String reservationNo, Long amount, Instant dueAt) {

    enum Type { REQUESTED, CONFIRMED, PAYMENT, BALANCE, CANCELLED }

    /** 확정은 관리자 사유 없이 결과만 알린다. */
    static ReservationAlimtalkMessage confirmed(Reservation reservation) {
        return new ReservationAlimtalkMessage(Type.CONFIRMED, reservation.getBookerPhone(),
                reservation.getReservationNo(), null, null);
    }

    /** 취소 주체나 환불 여부와 관계없이 취소 결과만 알린다. */
    static ReservationAlimtalkMessage cancelled(Reservation reservation) {
        return new ReservationAlimtalkMessage(Type.CANCELLED, reservation.getBookerPhone(),
                reservation.getReservationNo(), null, null);
    }

    /** 입금 합계와 구분해 이번에 받은 금액만 알린다. */
    static ReservationAlimtalkMessage payment(Reservation reservation, long amount) {
        return new ReservationAlimtalkMessage(Type.PAYMENT, reservation.getBookerPhone(),
                reservation.getReservationNo(), amount, null);
    }

    /** 전액 방식에서 일부만 입금한 경우에는 고객 상세처럼 첫 입금 기한을 안내한다. */
    static ReservationAlimtalkMessage balance(Reservation reservation, long amount) {
        Instant dueAt = reservation.getBalanceDueAt();
        return new ReservationAlimtalkMessage(Type.BALANCE, reservation.getBookerPhone(),
                reservation.getReservationNo(), amount, dueAt != null ? dueAt : reservation.getDepositDueAt());
    }

    /** 이벤트를 문자열로 바꿔도 수신자와 예약 정보는 남기지 않는다. */
    @Override
    public String toString() {
        return "ReservationAlimtalkMessage[type=" + type + "]";
    }
}
