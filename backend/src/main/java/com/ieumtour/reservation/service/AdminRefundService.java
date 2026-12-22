package com.ieumtour.reservation.service;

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
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.repository.CardCancellationRepository;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.RefundRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
    private final Clock clock;

    /**
     * 직접 취소·거절과 환불 등록. 출발건 → 예약 순서로 잠근 뒤 상태 → 카드 주문 → 받은 돈 → 수수료 순으로 확인하고, 하나라도 어긋나면
     * 예외로 트랜잭션을 되돌려 아무것도 남기지 않는다. 같은 요청을 다시 보내면 예약상태가 이미 바뀌어 상태 확인에서 멈춘다.
     */
    @Transactional
    public AdminRefundCreateResult create(long reservationId, AdminRefundRequest.Create request, long adminId) {
        if (request.reasonType() == Refund.ReasonType.MIN_PAX_NOT_MET) {
            throw BusinessException.invalidField("reasonType", "직접 처리에서 고를 수 없는 사유입니다.");
        }
        long expectedPaidTotal = request.expectedPaidTotal().longValueExact();
        long cancelFee = request.cancelFee().longValueExact();

        Reservation reservation = reservationService.lockForRefund(reservationId);
        ReservationStatusPolicy.requireDirectCancelOrReject(reservation.getStatus(), request.fromStatus(), request.status());
        if (!cardPayments.closeIfSafe(reservation)) {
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
