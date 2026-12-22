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

    /** 환불 등록 때 입금별 재시도 키를 한 번만 만들고 취소 대기로 남긴다. */
    public CardCancellation(Refund refund, long paymentId, long amount) {
        this.refundId = refund.getId();
        this.paymentId = paymentId;
        this.amount = amount;
        this.status = Status.PENDING;
        this.requestId = UUID.randomUUID();
        this.createdBy = refund.getCreatedBy();
        this.updatedBy = refund.getCreatedBy();
    }
}
