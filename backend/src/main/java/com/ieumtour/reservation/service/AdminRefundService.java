package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PARTIAL_CANCEL_UNAVAILABLE;
import static com.ieumtour.reservation.service.ReservationErrorCode.REFUND_AMOUNT_CHANGED;
import static com.ieumtour.reservation.service.ReservationErrorCode.REFUND_INVALID_STATUS;
import static com.ieumtour.reservation.service.ReservationErrorCode.REFUND_NOT_FOUND;
import static com.ieumtour.reservation.service.ReservationErrorCode.RESERVATION_NOT_FOUND;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.AdminCardCancellation;
import com.ieumtour.reservation.dto.AdminRefundCompleteResult;
import com.ieumtour.reservation.dto.AdminRefundCreateResult;
import com.ieumtour.reservation.dto.AdminRefundRequest;
import com.ieumtour.reservation.dto.AdminRefundSummary;
import com.ieumtour.reservation.entity.CardCancellation;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.repository.CardCancellationRepository;
import com.ieumtour.reservation.repository.CardCancellationRepository.Charge;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.RefundRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.reservation.service.AdminCardRefundService.CheckedPartial;
import com.ieumtour.reservation.service.ReservationRefundService.Allocation;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 환불(A-35): 직접 취소·거절과 환불 등록, 이체 완료 기록, 목록. 트랜잭션은 이 서비스가 연다. */
@Service
@RequiredArgsConstructor
public class AdminRefundService {

    private final ReservationService reservationService;
    private final ReservationRefundService reservationRefunds;
    private final CardCancellationRepository cancellations;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final ReservationCardPaymentGuard cardPayments;
    private final ReservationRepository reservations;
    private final CardPaymentAttemptRepository attempts;
    private final Clock clock;

    /** 등록 전에 한 시점의 자료로 확인한다. 준비 주문을 닫거나 행을 잠그지 않는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    Partial prepare(long reservationId, AdminRefundRequest.Create request) {
        return validate(reservationId, request, false).partial();
    }

    private record Registration(Reservation reservation, long paidTotal, long cancelFee, Partial partial) {}

    /** 잠그기 전과 후 모두 전이 → 카드 주문 → 받은 돈 → 수수료 순서로 확인한다. */
    private Registration validate(long reservationId, AdminRefundRequest.Create request, boolean lock) {
        if (request.reasonType() == Refund.ReasonType.MIN_PAX_NOT_MET) {
            throw BusinessException.invalidField("reasonType", "직접 처리에서 고를 수 없는 사유입니다.");
        }
        long expectedPaidTotal = request.expectedPaidTotal().longValueExact();
        long cancelFee = request.cancelFee().longValueExact();

        Reservation reservation = lock
                ? reservationService.lockForRefund(reservationId)
                : reservations.findDetail(reservationId);
        if (reservation == null) {
            throw new BusinessException(RESERVATION_NOT_FOUND);
        }
        ReservationStatusPolicy.requireDirectCancelOrReject(reservation.getStatus(), request.fromStatus(), request.status());
        if (lock ? !cardPayments.closeIfSafe(reservation) : hasPendingApproval(reservation)) {
            throw new BusinessException(ReservationErrorCode.CARD_PAYMENT_IN_PROGRESS);
        }

        long paidTotal = paidTotal(reservationId);
        if (paidTotal != expectedPaidTotal) {
            throw new BusinessException(REFUND_AMOUNT_CHANGED);
        }
        if (cancelFee > paidTotal) {
            throw BusinessException.invalidField("cancelFee", "수수료는 받은 돈보다 클 수 없습니다.");
        }
        boolean feeFree = request.status() == ReservationStatus.REJECTED
                || request.reasonType() == Refund.ReasonType.AGENCY;
        if (feeFree && cancelFee != 0) {
            throw BusinessException.invalidField("cancelFee", "거절과 여행사 사정 취소는 수수료를 받을 수 없습니다.");
        }

        return new Registration(reservation, paidTotal, cancelFee, partial(reservation, paidTotal, cancelFee));
    }

    /** 승인 중이거나 확인이 필요한 주문은 잠금 전에도 환불을 막는다. */
    private boolean hasPendingApproval(Reservation reservation) {
        if (reservation.getPaymentMethod() != PaymentMethod.CARD) {
            return false;
        }
        var order = attempts.findOpen(reservation.getId());
        return order != null && order.getStatus() != CardPaymentAttempt.Status.READY;
    }

    record Partial(List<Allocation> allocations, Charge charge) {
        /** 결제 식별값을 로그에 남기지 않는다. */
        @Override
        public String toString() {
            return "Partial";
        }
    }

    /** 최근 입금부터 배분하므로 마지막 한 건만 입금의 일부를 돌려줄 수 있다. */
    private Partial partial(Reservation reservation, long paidTotal, long fee) {
        long amount = paidTotal - fee;
        if (reservation.getPaymentMethod() != PaymentMethod.CARD || fee == 0 || amount == 0) {
            return null;
        }
        long id = reservation.getId();
        var allocations = reservationRefunds.allocate(id, amount);
        var last = allocations.getLast();
        var payment = payments.findByReservationIdAndId(id, last.paymentId())
                .orElseThrow(() -> new BusinessException(REFUND_AMOUNT_CHANGED));
        if (last.amount() == payment.getAmount()) {
            return null;
        }
        // 승인 주문과 맞지 않는 입금은 취소를 실행할 때도 거절된다
        var charge = cancellations.charge(id, last.paymentId());
        if (charge == null) {
            throw new BusinessException(CARD_PARTIAL_CANCEL_UNAVAILABLE);
        }
        return new Partial(List.copyOf(allocations), charge);
    }

    /** 업체 확인이 없는 호출은 부분취소가 필요하지 않을 때만 등록한다. */
    @Transactional
    public AdminRefundCreateResult create(long reservationId, AdminRefundRequest.Create request, long adminId) {
        return create(reservationId, request, adminId, null);
    }

    /** 출발건 → 예약 → 주문 순서로 잠그고, 조회한 입금·승인 주문·배분이 그대로일 때만 등록한다. */
    @Transactional
    AdminRefundCreateResult create(long reservationId, AdminRefundRequest.Create request, long adminId,
            CheckedPartial checked) {
        Registration registration = validate(reservationId, request, true);
        if (!Objects.equals(registration.partial(), checked == null ? null : checked.partial)) {
            throw new BusinessException(REFUND_AMOUNT_CHANGED);
        }
        Reservation reservation = registration.reservation();
        long paidTotal = registration.paidTotal();
        long cancelFee = registration.cancelFee();

        // 모든 확인이 끝난 뒤에만 상태·이력·좌석을 바꾼다(changeForRefund 안의 전이 확인은 A-31 같은 다른 호출자를 위한 것이다)
        reservationService.changeForRefund(reservation, request.fromStatus(), request.status(), request.reason(), adminId);

        long refundAmount = paidTotal - cancelFee;
        Refund refund = null;
        if (refundAmount > 0) {
            refund = reservationRefunds.save(new Refund(reservationId, request.reasonType(), paidTotal, cancelFee, adminId),
                    reservation.getPaymentMethod());
        }
        // 환불 행이 없으면(전액 수수료) 결제상태는 그대로다 — 다시 계산하지 않는다
        PaymentStatus paymentStatus = refund == null
                ? reservation.getPaymentStatus()
                : reservationService.refreshPaymentStatus(reservationId, adminId, request.reason());
        return new AdminRefundCreateResult(refund == null ? null : refund.getId(),
                refund == null ? null : refund.getStatus(), reservationId, reservation.getStatus(),
                paymentStatus, refundAmount);
    }

    /**
     * 이체 완료 기록. 예약 행을 잠가 같은 예약의 완료 요청을 한 줄로 세우고, 잠근 뒤에 환불을 읽어 여전히 대기인지 본다.
     * 출발건은 잠그지 않는다(좌석·예약상태를 바꾸지 않는다). 계좌는 가린 값만 저장한다.
     */
    @Transactional
    public AdminRefundCompleteResult complete(long refundId, AdminRefundRequest.Complete request, long adminId) {
        if (request.fromStatus() != RefundStatus.PENDING || request.status() != RefundStatus.DONE) {
            throw BusinessException.invalidField("status", "대기에서 완료로만 바꿀 수 있습니다.");
        }
        long reservationId = refunds.findReservationId(refundId).orElseThrow(() -> new BusinessException(REFUND_NOT_FOUND));
        Reservation reservation = reservationService.lockReservation(reservationId);
        if (reservation.getPaymentMethod() == PaymentMethod.CARD) {
            throw new BusinessException(ReservationErrorCode.REFUND_METHOD_MISMATCH);
        }
        Refund refund = refunds.findById(refundId).orElseThrow(() -> new BusinessException(REFUND_NOT_FOUND));
        if (refund.getStatus() != RefundStatus.PENDING) {
            throw new BusinessException(REFUND_INVALID_STATUS);
        }
        refund.complete(maskFirst(request.refundBank()), maskAccount(request.refundAccount()), maskFirst(request.refundHolder()),
                adminId, clock.instant().truncatedTo(ChronoUnit.MICROS));
        PaymentStatus paymentStatus = reservationService.refreshPaymentStatus(reservationId, adminId, null);
        return new AdminRefundCompleteResult(refund.getId(), refund.getStatus(),
                KoreaTime.toApi(refund.getRefundedAt()), paymentStatus);
    }

    /** 환불과 카드 취소 목록을 같은 시점에서 읽는다. 대기는 생성 순, 완료는 완료 시각이 늦은 순이다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<AdminRefundSummary> list(RefundStatus status, Pageable pageable) {
        Sort sort = status == RefundStatus.PENDING
                ? Sort.by("id")
                : Sort.by(Sort.Order.desc("refundedAt"), Sort.Order.desc("id"));
        var page = refunds.findList(status, PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort));
        var cardIds = page.stream().filter(row -> row.paymentMethod() == PaymentMethod.CARD)
                .map(RefundRepository.Row::id).toList();
        var byRefund = cardCancellations(cardIds);
        return page.map(row -> new AdminRefundSummary(row.id(), row.reservationId(), row.reservationNo(),
                row.reasonType(), row.paidTotal(), row.cancelFee(), row.refundAmount(), row.status(),
                KoreaTime.toApi(row.refundedAt()), row.paymentMethod(), byRefund.getOrDefault(row.id(), List.of())));
    }

    /** 처리 시작 후 5분이 된 건은 저장 상태를 바꾸지 않고 목록에서만 확인 필요로 보낸다. */
    private Map<Long, List<AdminCardCancellation>> cardCancellations(List<Long> refundIds) {
        if (refundIds.isEmpty()) {
            return Map.of();
        }
        Instant cutoff = clock.instant().minus(5, ChronoUnit.MINUTES);
        Map<Long, List<AdminCardCancellation>> byRefund = new HashMap<>();
        for (var row : cancellations.findList(refundIds)) {
            var status = row.status();
            if (status == CardCancellation.Status.PROCESSING && !row.startedAt().isAfter(cutoff)) {
                status = CardCancellation.Status.CHECK_REQUIRED;
            }
            byRefund.computeIfAbsent(row.refundId(), id -> new ArrayList<>()).add(new AdminCardCancellation(
                    row.paymentType(), row.amount(), status, KoreaTime.toApi(row.canceledAt()), row.resultCode()));
        }
        return byRefund;
    }

    /** 정정되지 않은 입금의 합. 추가요금(EXTRA)도 받은 돈이므로 포함한다. */
    private long paidTotal(long reservationId) {
        return payments.sumActive(reservationId, true, Payment.Type.EXTRA).longValueExact();
    }

    // 계좌번호는 뒤 4자리만 남긴다. [미확정] 몇 글자를 남길지는 환불 담당과 정한다(reservation.md A-35).
    private static String maskAccount(String account) {
        return "*".repeat(account.length() - 4) + account.substring(account.length() - 4);
    }

    // 은행명·예금주는 첫 글자만 남기고, 한 글자면 모두 가린다. 명세는 세 칸 모두 가린 값만 저장하라고 한다(erd.md 5.4). [미확정] 남길 글자 수
    private static String maskFirst(String text) {
        return text.length() == 1 ? "*" : text.charAt(0) + "*".repeat(text.length() - 1);
    }
}
