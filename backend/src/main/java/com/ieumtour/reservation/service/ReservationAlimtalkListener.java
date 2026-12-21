package com.ieumtour.reservation.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
class ReservationAlimtalkListener {

    private final ReservationAlimtalkSender sender;

    /** 저장이 확정된 뒤에만 발송한다. 예외에 연락처가 있을 수 있어 원문은 남기지 않는다. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void afterCommit(ReservationAlimtalkMessage message) {
        try {
            sender.send(message);
        } catch (RuntimeException e) {
            log.warn("예약 알림톡 종류={} 모의 발송 실패", message.type());
        }
    }
}
