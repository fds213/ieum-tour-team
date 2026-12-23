package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action.CANCEL_UNMATCHED;
import static com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest.Action.CLOSE_NOT_FOUND;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CHECK_REQUIRED;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CONFIRMING;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_NOT_FOUND;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_UNAVAILABLE;
import static com.ieumtour.reservation.service.ReservationErrorCode.RESERVATION_NOT_FOUND;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest;
import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.service.ReservationCardPaymentApprovalService.Reconciliation;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReservationCardPaymentCheckService {
    private final CardPaymentAttemptRepository attempts;
    private final CardPaymentGateway gateway;
    private final ReservationCardPaymentApprovalService approval;
    private final ReservationCardPaymentUnmatchedService unmatched;
    private final Clock clock;

    /** 앞선 조회가 길어졌다면 그사이 끝났거나 하루가 지난 주문은 건너뛴다. */
    void check(long id) {
        var order = attempts.findById(id);
        if (order != null && (order.getStatus() == CONFIRMING || order.getStatus() == CHECK_REQUIRED)
                && order.getConfirmStartedAt().isAfter(clock.instant().minus(Duration.ofDays(1)))) {
            approval.apply(id, lookup(order));
        }
    }

    /** 확인 필요 주문은 즉시 조회하되, 거래 없음 종결은 한 시간 뒤에 시작한 조회에서만 허용한다. */
    public CardPaymentResult reconcile(long id, String orderId, AdminCardPaymentReconcileRequest request, long adminId) {
        var target = attempts.findForReconciliation(id, orderId);
        if (target == null) {
            throw new BusinessException(RESERVATION_NOT_FOUND);
        }
        var order = target.attempt();
        if (order == null) {
            throw new BusinessException(CARD_PAYMENT_NOT_FOUND);
        }
        var now = clock.instant();
        boolean due = order.getStatus() == CONFIRMING
                && !now.isBefore(order.getConfirmStartedAt().plus(Duration.ofMinutes(2)));
        boolean cancel = request.action() == CANCEL_UNMATCHED;
        if ((!due && order.getStatus() != CHECK_REQUIRED)
                || (cancel && ReservationCardPaymentUnmatchedService.busy(order, now))) {
            return CardPaymentResult.from(order, target.paymentStatus());
        }
        if (!gateway.isAvailable()) {
            throw new BusinessException(CARD_PAYMENT_UNAVAILABLE);
        }
        boolean close = request.action() == CLOSE_NOT_FOUND
                && !now.isBefore(order.getConfirmStartedAt().plus(Duration.ofHours(1)));
        var review = new Reconciliation(adminId, request.reason(), close, cancel ? order : null, now);
        var decision = approval.review(order.getId(), lookup(order), review);
        return decision.startedAt() == null ? decision.result() : unmatched.cancel(order, decision);
    }

    /** 조회가 예외로 끝나도 응답이 없는 주문으로 기록한다. */
    private CardPaymentGateway.Result lookup(CardPaymentAttempt order) {
        try {
            return gateway.lookup(order.getPaymentKey());
        } catch (RuntimeException e) {
            return new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.CHECK_REQUIRED, null);
        }
    }
}
