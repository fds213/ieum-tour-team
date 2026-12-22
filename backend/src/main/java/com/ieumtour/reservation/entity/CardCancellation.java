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
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 환불 한 건에서 카드 입금 하나에 배정한 취소 금액과 처리 상태. */
@Entity
@Table(name = "card_cancellation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CardCancellation extends BaseTimeEntity {
    public enum Status { PENDING, PROCESSING, CHECK_REQUIRED, DONE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "refund_id", nullable = false, updatable = false)
    private long refundId;
    @Column(name = "payment_id", nullable = false, updatable = false)
    private long paymentId;
    @Column(name = "amount", nullable = false, updatable = false)
    private long amount;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status;
    @Column(name = "request_id", nullable = false, updatable = false)
    private UUID requestId;
    @Column(name = "requested_at")
    private Instant requestedAt;
    @Column(name = "processed_by")
    private Long processedBy;
    @Column(name = "transaction_key", length = 200)
    private String transactionKey;
    @Column(name = "started_at")
    private Instant startedAt;
    @Column(name = "canceled_at")
    private Instant canceledAt;
    @Column(name = "result_code", length = 100)
    private String resultCode;
    @Column(name = "created_by", updatable = false)
    private Long createdBy;
    @Column(name = "updated_by")
    private Long updatedBy;

    /** 환불 등록 때 입금별 요청번호를 한 번만 만들고 취소 대기로 남긴다. */
    public CardCancellation(Refund refund, long paymentId, long amount) {
        this.refundId = refund.getId();
        this.paymentId = paymentId;
        this.amount = amount;
        this.status = Status.PENDING;
        this.requestId = UUID.randomUUID();
        this.createdBy = refund.getCreatedBy();
        this.updatedBy = refund.getCreatedBy();
    }

    /** 다시 맡으면 앞 처리자가 가져온 응답은 저장하지 않는다. */
    public void start(long adminId, Instant now) {
        status = Status.PROCESSING;
        startedAt = now;
        processedBy = adminId;
        updatedBy = adminId;
    }

    /** 첫 조회를 통과한 뒤에만 현재 키의 기준 시각을 남긴다. */
    public Instant request(Instant now) {
        if (requestedAt == null) {
            requestedAt = now;
        }
        return requestedAt;
    }

    /** 분명한 거절일 때만 다음 요청에 쓸 키를 바꾼다. */
    public void check(String code, boolean rejected, Instant now) {
        status = Status.CHECK_REQUIRED;
        resultCode = code;
        if (rejected) {
            requestedAt = now.isAfter(requestedAt) ? now : requestedAt.plusNanos(1000);
        }
    }

    /** 대조한 거래만 완료로 남긴다. */
    public void finish(String key, Instant at) {
        status = Status.DONE;
        transactionKey = key;
        canceledAt = at;
        resultCode = null;
    }
}
