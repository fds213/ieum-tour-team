package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.service.ReservationErrorCode.PAYMENT_ALREADY_VOIDED;
import static com.ieumtour.reservation.service.ReservationErrorCode.PAYMENT_NOT_EDITABLE;
import static com.ieumtour.reservation.service.ReservationErrorCode.PAYMENT_NOT_FOUND;
import static com.ieumtour.reservation.service.ReservationErrorCode.PAYMENT_REQUEST_CONFLICT;
import static com.ieumtour.reservation.service.ReservationErrorCode.RESERVATION_NOT_FOUND;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.AdminPaymentRequest;
import com.ieumtour.reservation.dto.AdminPaymentResult;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminPaymentService {

    private final ReservationRepository reservations;
    private final PaymentRepository payments;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    @Transactional
    public AdminPaymentResult register(long reservationId, AdminPaymentRequest.Register request, long adminId) {
        if (request.paymentType() == Payment.Type.EXTRA) {
            throw BusinessException.invalidField("paymentType", "입금 유형을 다시 확인해 주세요.");
        }
        long amount = request.amount().longValueExact();
        Instant paidAt = request.paidAt().toInstant().truncatedTo(ChronoUnit.MICROS);
        Reservation reservation = lockReservation(reservationId);
        var existing = payments.findByReservationIdAndRequestId(reservationId, request.requestId());
        if (existing.isPresent()) {
            Payment payment = existing.get();
            if (!payment.matches(request.paymentType(), amount, request.depositorName(), paidAt)) {
                throw new BusinessException(PAYMENT_REQUEST_CONFLICT);
            }
            return result(reservation, payment, totals(reservationId));
        }

        checkEditable(reservation);
        Payment payment = payments.save(new Payment(reservationId, request.paymentType(), amount,
                request.depositorName(), paidAt, request.requestId(), adminId));
        PaymentStatus previous = reservation.getPaymentStatus();
        AdminPaymentResult result = updateStatus(reservation, payment, adminId, clock.instant());
        events.publishEvent(ReservationAlimtalkMessage.payment(reservation, amount));
        if (previous == PaymentStatus.UNPAID && result.paymentStatus() == PaymentStatus.DEPOSIT_PAID) {
            events.publishEvent(ReservationAlimtalkMessage.balance(reservation, result.balanceAmount()));
        }
        return result;
    }

    @Transactional
    public AdminPaymentResult voidPayment(long reservationId, long paymentId, String reason, long adminId) {
        Reservation reservation = lockReservation(reservationId);
        Payment payment = payments.findByReservationIdAndId(reservationId, paymentId)
                .orElseThrow(() -> new BusinessException(PAYMENT_NOT_FOUND));
        if (payment.getVoidedAt() != null) {
            throw new BusinessException(PAYMENT_ALREADY_VOIDED);
        }
        checkEditable(reservation);
        Instant now = clock.instant();
        payment.voidPayment(reason, adminId, now);
        return updateStatus(reservation, payment, adminId, now);
    }

    private Reservation lockReservation(long reservationId) {
        Reservation reservation = reservations.findForUpdate(reservationId);
        if (reservation == null) {
            throw new BusinessException(RESERVATION_NOT_FOUND);
        }
        return reservation;
    }

    private static void checkEditable(Reservation reservation) {
        ReservationStatus status = reservation.getStatus();
        PaymentStatus paymentStatus = reservation.getPaymentStatus();
        if (reservation.getPaymentMethod() == PaymentMethod.CARD
                || (status != ReservationStatus.REQUESTED && status != ReservationStatus.CONFIRMED)
                || paymentStatus == PaymentStatus.REFUND_PENDING || paymentStatus == PaymentStatus.REFUNDED) {
            throw new BusinessException(PAYMENT_NOT_EDITABLE);
        }
    }

    private AdminPaymentResult updateStatus(Reservation reservation, Payment payment, long adminId, Instant now) {
        Totals totals = totals(reservation.getId());
        PaymentStatus previous = reservation.getPaymentStatus();
        PaymentStatus next = PaymentStatus.UNPAID;
        if (totals.regular() > 0) {
            next = totals.regular() >= reservation.getTotalAmount() ? PaymentStatus.PAID : PaymentStatus.DEPOSIT_PAID;
        }
        if (previous != next) {
            reservation.updatePaymentStatus(next, adminId);
            reservations.saveHistory(new ReservationStatusHistory(reservation, previous, next, adminId, now));
        }
        return result(reservation, payment, totals);
    }

    private Totals totals(long reservationId) {
        try {
            return new Totals(payments.sumActive(reservationId, true, Payment.Type.EXTRA).longValueExact(),
                    payments.sumActive(reservationId, false, Payment.Type.EXTRA).longValueExact());
        } catch (ArithmeticException e) {
            throw BusinessException.invalidField("amount", "입금 합계가 저장할 수 있는 금액을 초과했습니다.");
        }
    }

    private static AdminPaymentResult result(Reservation reservation, Payment payment, Totals totals) {
        long balance = Math.max(reservation.getTotalAmount() - totals.regular(), 0);
        return new AdminPaymentResult(payment.getId(), reservation.getId(), KoreaTime.toApi(payment.getVoidedAt()),
                totals.paid(), balance, reservation.getPaymentStatus());
    }

    private record Totals(long paid, long regular) {}
}
