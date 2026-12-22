package com.ieumtour.reservation.service;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationUnpaidReleaseService {

    private final ReservationService reservations;
    private final ReservationRepository repository;
    private final PaymentRepository payments;
    private final ApplicationEventPublisher events;
    private final ReservationCardPaymentGuard cardPayments;
    private final Clock clock;

    /** 출발건 → 예약 순으로 잠근 뒤 다시 판단하고 상태·이력·좌석을 한 건씩 함께 저장한다. */
    @Transactional
    public void releaseIfOverdue(long reservationId) {
        var reservation = reservations.lockForRefund(reservationId);
        var now = KoreaTime.toApi(clock.instant());
        if (!ReservationStatusPolicy.canReleaseUnpaid(reservation, now, payments.existsByReservationId(reservationId))) {
            return;
        }
        if (!cardPayments.closeIfSafe(reservation)) {
            return;
        }
        reservation.cancelUnpaid();
        repository.saveHistory(ReservationStatusHistory.unpaidRelease(reservation, now.toInstant()));
        events.publishEvent(ReservationAlimtalkMessage.cancelled(reservation));
        reservations.releaseSeats(reservation);
    }
}
