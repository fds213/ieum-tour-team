package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CHECK_REQUIRED;

import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.reservation.service.CardPaymentGateway.Result;
import com.ieumtour.reservation.service.ReservationCardPaymentApprovalService.Decision;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
class ReservationCardPaymentUnmatchedService {
    private final ReservationCardPaymentApprovalService approval;
    private final CardPaymentGateway gateway;
    private final TransactionTemplate transaction;
    private final Clock clock;

    /** 첫 조회 전과 예약·주문 잠금 뒤에 같은 간격을 확인한다. */
    static boolean busy(CardPaymentAttempt order, Instant now) {
        var started = order.getUnmatchedCancelStartedAt();
        return started != null && now.isBefore(started.plus(Duration.ofMinutes(5)));
    }

    /** 입금 판정을 먼저 마친 뒤 이번에 조회한 같은 거래의 남은 금액만 취소한다. */
    static boolean canStart(CardPaymentAttempt order, Result lookup, Instant now) {
        if (order.getStatus() != CHECK_REQUIRED || !"RESULT_MISMATCH".equals(order.getResultCode())
                || busy(order, now) || !(lookup instanceof Payment p) || !same(order, p)
                || !("DONE".equals(p.status()) || "WAITING_FOR_DEPOSIT".equals(p.status())
                || "PARTIAL_CANCELED".equals(p.status())) || p.balanceAmount() <= 0) {
            return false;
        }
        var requested = order.getUnmatchedCancelRequestedAt();
        if (requested == null) {
            return true;
        }
        if (!now.isBefore(requested.plus(Duration.ofDays(15)))) {
            return false;
        }
        // 주문 금액과 승인 금액이 다를 수 있어 업체의 원금과 기준 시각 전 취소 내역으로 잔액을 대조한다.
        long balance = p.totalAmount();
        for (var c : p.cancels()) {
            if (order.getRequestId().toString().equals(c.cancelReason()) || !"DONE".equals(c.cancelStatus())
                    || c.canceledAt().getEpochSecond() >= requested.getEpochSecond() || c.cancelAmount() > balance) {
                return false;
            }
            balance -= c.cancelAmount();
        }
        return balance == p.balanceAmount();
    }

    /** 처리권을 커밋한 요청만 업체를 부르고, 결과를 저장할 때 시작 시각으로 이어받은 요청을 구분한다. */
    CardPaymentResult cancel(CardPaymentAttempt order, Decision decision) {
        var result = send(order, decision.requestedAt());
        return transaction.execute(s -> approval.locked(order.getId(), null, null, (r, current) -> {
            if (!decision.startedAt().equals(current.getUnmatchedCancelStartedAt())) {
                return;
            }
            if (result instanceof Payment p && same(current, p) && p.balanceAmount() == 0
                    && ("CANCELED".equals(p.status()) || "PARTIAL_CANCELED".equals(p.status()))) {
                current.fail("CANCELED");
            } else if (result instanceof Failure failure && failure.type() == FailureType.FAILED) {
                current.rejectedUnmatchedCancel(clock.instant());
            }
        }).result());
    }

    /** 금액 없이 요청번호만 사유로 보낸다. 응답이 끊겨도 키를 바꾸지 않는다. */
    private Result send(CardPaymentAttempt order, Instant requestedAt) {
        var id = order.getRequestId();
        try {
            return gateway.cancelRemaining(order.getPaymentKey(), id, CardCancellationKey.of(id, requestedAt));
        } catch (RuntimeException e) {
            return new Failure(FailureType.CHECK_REQUIRED, null);
        }
    }

    /** 주문번호와 업체 식별값이 모두 같아야 같은 거래다. */
    private static boolean same(CardPaymentAttempt order, Payment p) {
        return order.getOrderId().equals(p.orderId()) && order.getPaymentKey().equals(p.paymentKey());
    }
}
