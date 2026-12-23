package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.*;
import static com.ieumtour.reservation.entity.PaymentStatus.*;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_NOT_FOUND;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.entity.*;
import com.ieumtour.reservation.repository.*;
import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
class ReservationCardPaymentApprovalService {
    private static final String MISMATCH = "RESULT_MISMATCH";
    private final PlatformTransactionManager manager;
    private final ReservationRepository reservations;
    private final CardPaymentAttemptRepository attempts;
    private final PaymentRepository payments;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /** 승인 응답과 재조회가 같은 길로 들어온다. 저장 실패 시 롤백을 마친 뒤 다시 잠근다. */
    CardPaymentResult apply(long id, CardPaymentGateway.Result result) {
        return review(id, result, null).result();
    }

    record Reconciliation(long adminId, String reason, boolean closeNotFound, CardPaymentAttempt cancelTarget) {}

    record Decision(CardPaymentResult result, Instant startedAt, Instant requestedAt) {}

    /** 담당자가 조회했으면 결과를 저장하는 트랜잭션에 사유와 조회자도 함께 남긴다. */
    Decision review(long id, CardPaymentGateway.Result result, Reconciliation review) {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionTemplate.PROPAGATION_REQUIRES_NEW);
        try {
            return tx.execute(s -> locked(id, review, result, (r, order) -> applyResult(r, order, result,
                    review != null && review.closeNotFound() && order.getUnmatchedCancelStartedAt() == null)));
        } catch (BusinessException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("카드 승인 반영 실패 id={} 예외={}", id, e.getClass().getSimpleName());
            return tx.execute(s -> locked(id, review, null, (r, order) -> order.requireCheck(
                    order.getUnmatchedCancelStartedAt() != null || MISMATCH.equals(order.getResultCode())
                            ? MISMATCH : "SAVE_FAILED")));
        }
    }

    /** 먼저 끝낸 요청이 있으면 늦게 도착한 응답이나 저장 실패로 덮어쓰지 않는다. */
    Decision locked(long id, Reconciliation review, CardPaymentGateway.Result lookup,
            BiConsumer<Reservation, CardPaymentAttempt> change) {
        Long reservationId = attempts.findReservationId(id);
        if (reservationId == null) throw new BusinessException(CARD_PAYMENT_NOT_FOUND);
        var reservation = reservations.findForUpdate(reservationId);
        var order = attempts.lockById(id);
        if (order == null || reservation == null || order.getReservationId() != reservationId) {
            throw new BusinessException(CARD_PAYMENT_NOT_FOUND);
        }
        var before = review == null ? null : review.cancelTarget();
        if (before != null && !Objects.equals(before.getUnmatchedCancelStartedAt(), order.getUnmatchedCancelStartedAt())) {
            return new Decision(CardPaymentResult.from(order, reservation.getPaymentStatus()), null, null);
        }
        if (order.getStatus() == CONFIRMING || order.getStatus() == CHECK_REQUIRED) {
            change.accept(reservation, order);
        }
        var result = CardPaymentResult.from(order, reservation.getPaymentStatus());
        if (review != null) {
            var now = clock.instant();
            order.recordReconciliation(review.adminId(), review.reason(), now);
            if (before != null && lookup instanceof CardPaymentGateway.Payment p
                    && ReservationCardPaymentUnmatchedService.canStart(order, p, now)) {
                order.startUnmatchedCancel(now, p.balanceAmount());
                return new Decision(result, order.getUnmatchedCancelStartedAt(), order.getUnmatchedCancelRequestedAt());
            }
        }
        return new Decision(result, null, null);
    }

    /** 다른 거래의 상태로 주문을 닫지 않는다. 취소를 시작한 뒤에는 전액 취소만 인정한다. */
    private void applyResult(Reservation r, CardPaymentAttempt order, CardPaymentGateway.Result result, boolean close) {
        boolean cancelling = order.getUnmatchedCancelStartedAt() != null;
        String prior = order.getResultCode();
        boolean keep = MISMATCH.equals(prior) || "OTHER_PAYMENT".equals(prior) || "SAVE_FAILED".equals(prior);
        if (!(result instanceof CardPaymentGateway.Payment p)) {
            var failure = (CardPaymentGateway.Failure) result;
            if (close && failure != null && "NOT_FOUND_PAYMENT".equals(failure.code())) {
                order.closeNotFound(failure.code());
            } else if (cancelling) {
                order.requireCheck(MISMATCH);
            } else if (keep) {
                return;
            } else if (failure != null && failure.type() == CardPaymentGateway.FailureType.FAILED) {
                order.fail(code(failure.code()));
            } else {
                order.requireCheck(code(failure == null ? null : failure.code()));
            }
            return;
        }
        if (!order.getOrderId().equals(p.orderId()) || !order.getPaymentKey().equals(p.paymentKey())) {
            if (close) {
                order.closeNotFound("OTHER_PAYMENT");
            } else {
                order.requireCheck(cancelling ? MISMATCH : "OTHER_PAYMENT");
            }
        } else if (p.balanceAmount() == 0 && ("CANCELED".equals(p.status()) || "PARTIAL_CANCELED".equals(p.status()))) {
            order.fail("CANCELED");
        } else if (cancelling) {
            order.requireCheck(MISMATCH);
        } else {
            switch (p.status()) {
                case "ABORTED", "EXPIRED" -> order.fail(p.status());
                case "DONE" -> deposit(r, order, p);
                case "PARTIAL_CANCELED", "WAITING_FOR_DEPOSIT" -> order.requireCheck(MISMATCH);
                default -> { if (!keep) order.requireCheck(code(p.status())); }
            }
        }
    }

    /** 업체 코드가 비었거나 이유 칸에 들어갈 수 없거나 담당자가 끝냈다는 표시와 겹치면 응답 없음으로 기록한다. */
    private static String code(String value) {
        return value != null && value.matches("(?U)[^\\s\\x00]{1,100}")
                && !value.startsWith(CardPaymentAttempt.STORE_CHECKED) ? value : "NO_RESPONSE";
    }

    /** 기한은 승인 시작 때 판단했다. 주문과 지금 낼 돈이 여전히 같을 때만 입금한다. */
    private void deposit(Reservation r, CardPaymentAttempt order, CardPaymentGateway.Payment p) {
        if (!"KRW".equals(p.currency()) || !"카드".equals(p.method()) || p.easyPay()
                || p.totalAmount() != order.getAmount() || p.balanceAmount() != order.getAmount()) {
            order.requireCheck(MISMATCH);
            return;
        }
        long paid = payments.sumActive(r.getId(), false, Payment.Type.EXTRA).longValueExact();
        var due = ReservationDetailService.nextPayment(r, paid);
        if (r.getPaymentMethod() != PaymentMethod.CARD || due == null || due.paymentType() != order.getPaymentType()
                || due.amount() != order.getAmount()) {
            order.requireCheck("SAVE_FAILED");
            return;
        }
        order.approve(p.approvedAt());
        payments.save(new Payment(order));
        var previous = r.getPaymentStatus();
        long balance = r.getTotalAmount() - Math.addExact(paid, order.getAmount());
        var next = balance <= 0 ? PAID : DEPOSIT_PAID;
        r.applyCardPayment(next);
        reservations.saveHistory(new ReservationStatusHistory(r, previous, next, clock.instant()));
        events.publishEvent(ReservationAlimtalkMessage.payment(r, order.getAmount()));
        if (previous == UNPAID && next == DEPOSIT_PAID) {
            events.publishEvent(ReservationAlimtalkMessage.balance(r, balance));
        }
    }
}
