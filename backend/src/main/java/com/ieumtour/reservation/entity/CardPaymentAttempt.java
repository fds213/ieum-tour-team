package com.ieumtour.reservation.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "card_payment_attempt")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CardPaymentAttempt extends BaseTimeEntity {
    public enum Status { READY, CONFIRMING, CHECK_REQUIRED, APPROVED, FAILED, EXPIRED }

    /** 담당자가 시험 상점을 확인하고 끝낸 주문의 결과 코드 앞에만 붙인다. */
    public static final String STORE_CHECKED = "STORE_CHECKED_";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "reservation_id", nullable = false, updatable = false)
    private long reservationId;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;
    @Column(name = "order_id", nullable = false, updatable = false, length = 64)
    private String orderId;
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, updatable = false, length = 10)
    private Payment.Type paymentType;
    @Column(name = "amount", nullable = false, updatable = false)
    private long amount;
    @Column(name = "due_at", nullable = false, updatable = false)
    private Instant dueAt;
    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;
    @Column(name = "payment_key", length = 200)
    private String paymentKey;
    @Column(name = "request_id")
    private UUID requestId;
    @Column(name = "confirm_started_at")
    private Instant confirmStartedAt;
    @Column(name = "approved_at")
    private Instant approvedAt;
    @Column(name = "result_code", length = 100)
    private String resultCode;
    @Column(name = "reconcile_reason", length = 500)
    private String reconcileReason;
    @Column(name = "reconciled_by")
    private Long reconciledBy;
    @Column(name = "reconciled_at")
    private Instant reconciledAt;
    @Column(name = "unmatched_cancel_started_at")
    private Instant unmatchedCancelStartedAt;
    @Column(name = "unmatched_cancel_requested_at")
    private Instant unmatchedCancelRequestedAt;

    /** 예약번호와 관계없는 주문번호를 발급하고, 준비 시점의 청구 내용을 저장한다. */
    public CardPaymentAttempt(long reservationId, Payment.Type type, long amount, Instant dueAt, Instant expiresAt) {
        this.reservationId = reservationId;
        this.orderId = UUID.randomUUID().toString();
        this.status = Status.READY;
        this.paymentType = type;
        this.amount = amount;
        this.dueAt = dueAt;
        this.expiresAt = expiresAt;
    }

    /** 유효한 주문을 다시 열어도 처음 정한 만료 시각을 연장하지 않는다. */
    public boolean reusable(Payment.Type type, long amount, Instant dueAt, Instant now, Instant latestExpiry) {
        return status == Status.READY && paymentType == type && this.amount == amount && this.dueAt.equals(dueAt)
                && !now.isAfter(expiresAt) && !expiresAt.isAfter(latestExpiry);
    }

    /** 준비만 한 주문을 닫는다. */
    public void expire() {
        if (status != Status.READY) {
            throw new IllegalStateException("준비한 주문만 만료시킬 수 있습니다.");
        }
        status = Status.EXPIRED;
    }

    /** 승인 요청 전에 결제 식별값과 재시도 키를 한 번만 정한다. */
    public void startConfirmation(String paymentKey, Instant now) {
        if (status != Status.READY) throw new IllegalStateException("이미 처리한 주문입니다.");
        this.paymentKey = paymentKey;
        requestId = UUID.randomUUID();
        confirmStartedAt = now.truncatedTo(ChronoUnit.MICROS);
        status = Status.CONFIRMING;
    }

    /** 재조회로 승인이 확인되면 이전 오류도 지운다. */
    public void approve(Instant approvedAt) {
        if (unmatchedCancelStartedAt != null) throw new IllegalStateException("취소를 시작한 주문입니다.");
        this.approvedAt = approvedAt.truncatedTo(ChronoUnit.MICROS);
        resultCode = null;
        status = Status.APPROVED;
    }

    /** 입금되지 않은 것이 확인된 주문을 닫는다. */
    public void fail(String code) {
        status = Status.FAILED;
        resultCode = code;
    }

    /** 담당자가 시험 상점을 확인하고 끝낸 사실을 결과 코드에 남긴다. 앞선 조회 기록은 비우고 끝낸 사람의 것으로 다시 채운다. */
    public void closeNotFound(String code) {
        fail(STORE_CHECKED + code);
        reconciledBy = null;
        reconcileReason = null;
        reconciledAt = null;
    }

    /** 입금 여부가 불확실한 동안 새 주문을 막는다. */
    public void requireCheck(String code) {
        status = Status.CHECK_REQUIRED;
        resultCode = code;
    }

    /** 다른 요청이 먼저 주문을 끝냈어도 담당자가 마지막으로 조회한 기록은 남긴다. 거래 없음으로 끝낸 사람의 기록은 바꾸지 않는다. */
    public void recordReconciliation(long adminId, String reason, Instant now) {
        if (reconciledAt != null && resultCode != null && resultCode.startsWith(STORE_CHECKED)) return;
        reconciledBy = adminId;
        reconcileReason = reason;
        reconciledAt = now.truncatedTo(ChronoUnit.MICROS);
    }

    /** 조회한 뒤 일부 취소된 건을 다음에 가려내게 첫 기준 시각은 조회를 시작하기 전으로 남긴다. 이어받을 때는 시작 시각만 바꾼다. */
    public void startUnmatchedCancel(Instant now, Instant lookupStartedAt) {
        unmatchedCancelStartedAt = now.truncatedTo(ChronoUnit.MICROS);
        if (unmatchedCancelRequestedAt == null) {
            Instant looked = lookupStartedAt.truncatedTo(ChronoUnit.MICROS);
            // 그사이 서버 시계가 뒤로 갔어도 기준 시각이 시작 시각보다 늦지 않게 한다.
            unmatchedCancelRequestedAt = looked.isAfter(unmatchedCancelStartedAt) ? unmatchedCancelStartedAt : looked;
        }
    }

    /** 분명한 거절을 저장할 때만 다음 요청의 키와 15일 기한을 갱신한다. */
    public void rejectedUnmatchedCancel(Instant now) {
        Instant next = now.truncatedTo(ChronoUnit.MICROS);
        unmatchedCancelStartedAt = next.isAfter(unmatchedCancelStartedAt)
                ? next : unmatchedCancelStartedAt.plus(1, ChronoUnit.MICROS);
        unmatchedCancelRequestedAt = unmatchedCancelStartedAt;
    }
}
