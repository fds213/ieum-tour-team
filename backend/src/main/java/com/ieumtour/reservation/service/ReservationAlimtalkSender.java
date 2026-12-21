package com.ieumtour.reservation.service;

interface ReservationAlimtalkSender {

    /** 저장이 끝난 예약의 알림 한 건을 처리한다. */
    void send(ReservationAlimtalkMessage message);
}
