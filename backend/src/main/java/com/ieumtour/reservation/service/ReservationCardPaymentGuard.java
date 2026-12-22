package com.ieumtour.reservation.service;

import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ReservationCardPaymentGuard {
    private final CardPaymentAttemptRepository attempts;

    /** 예약을 잠근 뒤 준비 주문만 닫는다. 승인 결과를 기다리는 동안에는 좌석을 풀 수 없다. */
    boolean closeIfSafe(Reservation reservation) {
        if (reservation.getPaymentMethod() != PaymentMethod.CARD) {
            return true;
        }
        var order = attempts.lockOpen(reservation.getId());
        if (order == null) {
            return true;
        }
        if (order.getStatus() != CardPaymentAttempt.Status.READY) {
            return false;
        }
        order.expire();
        return true;
    }
}
