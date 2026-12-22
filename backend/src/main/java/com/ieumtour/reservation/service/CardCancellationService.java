package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.AdminCardCancellation;
import com.ieumtour.reservation.dto.AdminCardRefundResult;
import com.ieumtour.reservation.entity.CardCancellation;
import com.ieumtour.reservation.entity.CardCancellation.Status;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.repository.CardCancellationRepository;
import com.ieumtour.reservation.repository.CardCancellationRepository.Charge;
import com.ieumtour.reservation.repository.RefundRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class CardCancellationService {
    private static final Outcome MISMATCH = new Outcome(null, "RESULT_MISMATCH", false);
    private final ReservationService reservations;
    private final RefundRepository refunds;
    private final CardCancellationRepository cancellations;
    private final EntityManager entities;
    private final TransactionTemplate tx;
    private final CardPaymentGateway gateway;
    private final Clock clock;

    private record Locked(Reservation reservation, Refund refund, List<CardCancellation> items) {
        /** 처리권을 넘긴 뒤 도착한 응답이나 이미 끝난 건을 가려낸다. */
        CardCancellation owned(CardCancellation previous) {
            return items.stream().filter(c -> c.getId().equals(previous.getId()) && c.getStatus() == Status.PROCESSING
                    && c.getStartedAt().equals(previous.getStartedAt())).findFirst().orElse(null);
        }
    }
    private record Target(CardCancellation item, Charge charge) {}
    private record Work(List<Target> pending, AdminCardRefundResult result) {}
    private record Outcome(CardPaymentGateway.Cancellation done, String fallbackCode, boolean rejected) {}

    /** 업체 호출 사이에만 짧게 잠근다. 한 건을 마치면 다음 건을 같은 트랜잭션에서 맡는다. */
    @Transactional(propagation = Propagation.NEVER)
    public AdminCardRefundResult cancel(long id, long adminId) {
        var work = tx.execute(status -> start(lock(id), adminId, true));
        while (work.result() == null) {
            var current = work.pending().getFirst();
            var outcome = process(work.pending());
            work = tx.execute(status -> finish(lock(id), current.item(), outcome, adminId));
        }
        return work.result();
    }

    /** 업체 응답을 기다리는 동안 다른 요청이 앞설 수 있어 매번 다시 읽는다. */
    private Locked lock(long id) {
        long reservationId = refunds.findReservationId(id)
                .orElseThrow(() -> new BusinessException(ReservationErrorCode.REFUND_NOT_FOUND));
        var reservation = reservations.lockReservation(reservationId);
        if (reservation.getPaymentMethod() != PaymentMethod.CARD) {
            throw new BusinessException(ReservationErrorCode.REFUND_METHOD_MISMATCH);
        }
        var refund = entities.find(Refund.class, id, LockModeType.PESSIMISTIC_WRITE);
        var items = cancellations.findByRefundIdOrderById(id);
        var total = items.stream().map(c -> BigInteger.valueOf(c.getAmount()))
                .reduce(BigInteger.ZERO, BigInteger::add);
        if (refund.getStatus() == RefundStatus.PENDING
                && (items.isEmpty() || !total.equals(BigInteger.valueOf(refund.getRefundAmount())))) {
            throw new BusinessException(ReservationErrorCode.REFUND_AMOUNT_CHANGED, "입금별 취소 금액의 합계가 환불액과 다릅니다.");
        }
        return new Locked(reservation, refund, items);
    }

    /** 최초 진입에서만 완료 여부와 설정을 검사한다. */
    private Work start(Locked state, long adminId, boolean first) {
        if (first && state.refund().getStatus() != RefundStatus.PENDING) {
            throw new BusinessException(ReservationErrorCode.REFUND_INVALID_STATUS);
        }
        if (first && !gateway.isAvailable()) {
            throw new BusinessException(ReservationErrorCode.CARD_PAYMENT_UNAVAILABLE);
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var cutoff = now.minus(5, ChronoUnit.MINUTES);
        if (state.items().stream().anyMatch(c -> c.getStatus() == Status.PROCESSING && c.getStartedAt().isAfter(cutoff))) {
            return response(state);
        }
        var pending = state.items().stream().filter(c -> c.getStatus() != Status.DONE)
                .map(c -> new Target(c, cancellations.charge(state.reservation().getId(), c.getPaymentId()))).toList();
        if (!pending.isEmpty()) {
            pending.getFirst().item().start(adminId, now);
            return new Work(pending, null);
        }
        if (state.refund().getStatus() == RefundStatus.PENDING) {
            state.refund().completeCard(adminId, now);
            reservations.refreshPaymentStatus(state.reservation().getId(), adminId, null);
        }
        return response(state);
    }

    /** 조회 결과와 첫 요청 시각을 모두 확인한 뒤에만 취소를 보낸다. */
    private Outcome process(List<Target> pending) {
        var work = pending.getFirst();
        var item = work.item();
        var card = work.charge();
        if (card == null || item.getAmount() > card.amount()) {
            return MISMATCH;
        }
        Outcome found = inspect(work, gateway.lookup(card.paymentKey()), true);
        Instant requestedAt = item.getRequestedAt();
        if (requestedAt != null && !clock.instant().isBefore(requestedAt.plus(15, ChronoUnit.DAYS))) {
            return new Outcome(found == null ? null : found.done(), item.getResultCode(), false);
        }
        if (found != null) {
            return found;
        }
        var blocked = checkPartials(pending);
        if (blocked != null) {
            return blocked;
        }
        Instant time = tx.execute(status -> {
            var owned = lock(item.getRefundId()).owned(item);
            return owned == null ? null : owned.request(clock.instant().truncatedTo(ChronoUnit.MICROS));
        });
        if (time == null || !clock.instant().isBefore(time.plus(15, ChronoUnit.DAYS))) {
            return new Outcome(null, item.getResultCode(), false);
        }
        var key = CardCancellationKey.of(item.getRequestId(), time);
        return inspect(work, gateway.cancel(card.paymentKey(), item.getAmount(), item.getRequestId(), key), false);
    }

    /** 앞 입금을 취소하기 전에 뒤의 부분취소를 확인한다. 이미 성공했다면 다른 입금을 취소하기 전에 복구한다. */
    private Outcome checkPartials(List<Target> pending) {
        var current = pending.getFirst().item();
        for (var next : pending.subList(1, pending.size())) {
            var card = next.charge();
            var item = next.item();
            if (card == null || item.getAmount() > card.amount()) {
                return MISMATCH;
            }
            if (item.getAmount() == card.amount()) {
                continue;
            }
            if (tx.execute(status -> lock(current.getRefundId()).owned(current)) == null) {
                return MISMATCH;
            }
            var check = inspect(next, gateway.lookup(card.paymentKey()), true);
            if (check == null) {
                continue;
            }
            if (check.done() == null) {
                return check;
            }
            if (!tx.execute(status -> recover(current, item, check.done()))) {
                return MISMATCH;
            }
        }
        return null;
    }

    /** 현재 건을 맡은 요청만 사전 조회에서 찾은 성공을 저장할 수 있다. */
    private boolean recover(CardCancellation current, CardCancellation previous, CardPaymentGateway.Cancellation done) {
        var state = lock(current.getRefundId());
        var item = state.items().stream().filter(c -> c.getRequestId().equals(previous.getRequestId()))
                .findFirst().orElse(null);
        if (state.owned(current) == null || item == null || item.getStatus() == Status.DONE
                || item.getAmount() != previous.getAmount() || item.getPaymentId() != previous.getPaymentId()
                || cancellations.existsByTransactionKey(done.transactionKey())) {
            return false;
        }
        item.start(current.getProcessedBy(), clock.instant().truncatedTo(ChronoUnit.MICROS));
        item.finish(done.transactionKey(), done.canceledAt());
        return true;
    }

    /** 업체 응답이 우리가 승인한 주문인지 본다. 환불을 등록하기 전에도 써서 실행에서 거절할 결제로 예약을 취소하지 않는다. */
    static boolean sameApproval(Charge card, CardPaymentGateway.Payment payment) {
        return card.paymentKey().equals(payment.paymentKey()) && card.orderId().equals(payment.orderId())
                && card.amount() == payment.totalAmount() && "KRW".equals(payment.currency());
    }

    /** null은 조회에서 미처리가 확인된 경우뿐이다. 부분취소도 있어 전체 결제 상태로 판정하지 않는다. */
    private Outcome inspect(Target work, CardPaymentGateway.Result result, boolean lookup) {
        if (result instanceof CardPaymentGateway.Failure error) {
            return new Outcome(null, error.code(), !lookup && error.type() == CardPaymentGateway.FailureType.FAILED);
        }
        var payment = (CardPaymentGateway.Payment) result;
        var card = work.charge();
        var item = work.item();
        if (sameApproval(card, payment)) {
            var matches = payment.cancels().stream()
                    .filter(c -> item.getRequestId().toString().equals(c.cancelReason())).toList();
            if (lookup && matches.isEmpty() && payment.balanceAmount() == card.amount()) {
                if (item.getAmount() < card.amount() && !payment.partialCancelable()) {
                    return new Outcome(null, "CARD_PARTIAL_CANCEL_UNAVAILABLE", false);
                }
                return null;
            }
            if (matches.size() == 1 && payment.balanceAmount() == card.amount() - item.getAmount()) {
                var c = matches.getFirst();
                if (c.cancelAmount() == item.getAmount() && "DONE".equals(c.cancelStatus())
                        && c.canceledAt() != null && c.transactionKey() != null
                        && c.transactionKey().matches("(?U)[^\\s\\p{Cc}]{1,200}")) {
                    return new Outcome(c, MISMATCH.fallbackCode(), false);
                }
            }
        }
        return MISMATCH;
    }

    /** 확인이 필요한 한 건에서 멈춘다. 같은 거래번호를 두 환불에 쓰지 않는다. */
    private Work finish(Locked state, CardCancellation previous, Outcome outcome, long adminId) {
        var item = state.owned(previous);
        if (item == null) {
            return response(state);
        }
        var done = outcome.done();
        if (done != null && !cancellations.existsByTransactionKey(done.transactionKey())) {
            item.finish(done.transactionKey(), done.canceledAt());
            return start(state, adminId, false);
        }
        String code = outcome.fallbackCode();
        item.check(code != null && code.matches("(?U)[^\\s\\p{Cc}]{1,100}") ? code : "NO_RESPONSE",
                outcome.rejected(), clock.instant().truncatedTo(ChronoUnit.MICROS));
        return response(state);
    }

    /** 응답에는 완료 시각과 표시용 정보만 담는다. */
    private Work response(Locked state) {
        var refund = state.refund();
        var rows = cancellations.findList(List.of(refund.getId())).stream().map(row -> new AdminCardCancellation(
                row.paymentType(), row.amount(), row.status(), KoreaTime.toApi(row.canceledAt()), row.resultCode())).toList();
        return new Work(List.of(), new AdminCardRefundResult(refund.getId(), refund.getStatus(),
                KoreaTime.toApi(refund.getRefundedAt()), state.reservation().getPaymentStatus(), rows));
    }
}
