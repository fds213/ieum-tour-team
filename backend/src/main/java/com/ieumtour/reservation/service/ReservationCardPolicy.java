package com.ieumtour.reservation.service;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.ReservationDetail.CardPayment;
import com.ieumtour.reservation.dto.ReservationDetail.CardPayment.PayBy;
import com.ieumtour.reservation.dto.ReservationDetail.CardPayment.State;
import com.ieumtour.reservation.dto.ReservationDetail.NextPayment;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class ReservationCardPolicy {
    private final PaymentRepository payments;
    private final CardPaymentAttemptRepository attempts;
    private final ReservationPaymentMethods methods;
    private final CardPaymentGateway gateway;
    private final Clock clock;

    /** 결제 경로는 상세를 읽은 방법에 관계없이 예약에 저장된 회원 번호로 정한다. */
    CardPayment guide(Reservation reservation, NextPayment next) {
        if (reservation.getPaymentMethod() != PaymentMethod.CARD) {
            return null;
        }
        var payBy = reservation.getMemberId() == null ? PayBy.RESERVATION_TOKEN : PayBy.MEMBER_SESSION;
        var open = attempts.findOpen(reservation.getId());
        return new CardPayment(payBy, evaluate(reservation, next, open, clock.instant()).state());
    }

    record Decision(State state, Instant firstDeadline) {}

    /** 승인 중인 주문을 먼저 확인하고, 자동 해제 대상의 첫 결제에만 마감 시각을 적용한다. */
    Decision evaluate(Reservation reservation, NextPayment next, CardPaymentAttempt open, Instant now) {
        if (open != null && open.getStatus() == CardPaymentAttempt.Status.CONFIRMING) {
            return new Decision(State.CONFIRMING, null);
        }
        if (open != null && open.getStatus() == CardPaymentAttempt.Status.CHECK_REQUIRED) {
            return new Decision(State.CHECK_REQUIRED, null);
        }
        if (next == null) {
            return new Decision(State.NONE, null);
        }
        var korea = KoreaTime.toApi(now);
        // 정정한 입금도 자동 해제를 막는다. 출발일이 지난 예약의 첫 결제는 실제 결제상태로 판단한다.
        boolean departed = reservation.getPaymentStatus() == PaymentStatus.UNPAID
                && reservation.getStatus() == ReservationStatus.REQUESTED
                && reservation.getDeparture().getDepartureDate().isBefore(korea.toLocalDate());
        boolean limited = ReservationStatusPolicy.unpaidReleaseTarget(reservation, payments.existsByReservationId(reservation.getId()));
        if (reservation.getChannel() != ReservationChannel.WEB || next.amount() < ReservationPaymentMethods.MIN_CARD_AMOUNT
                || departed || (limited && korea.isAfter(next.dueAt()))) {
            return new Decision(State.CLOSED, null);
        }
        if (methods.clientKey() == null || !gateway.isAvailable()) {
            return new Decision(State.UNAVAILABLE, null);
        }
        return new Decision(State.PAYABLE, limited ? next.dueAt().toInstant() : null);
    }
}
