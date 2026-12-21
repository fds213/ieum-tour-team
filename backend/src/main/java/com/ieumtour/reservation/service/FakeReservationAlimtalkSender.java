package com.ieumtour.reservation.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
class FakeReservationAlimtalkSender implements ReservationAlimtalkSender {

    /** 카카오에 연결하지 않고 알림 종류와 모의 결과만 남긴다. */
    @Override
    public void send(ReservationAlimtalkMessage message) {
        log.info("예약 알림톡 종류={} 모의 발송 성공", message.type());
    }
}
