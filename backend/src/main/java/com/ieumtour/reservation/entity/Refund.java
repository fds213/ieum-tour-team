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
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 환불 기록(erd.md 3.10). 배상액(compensation_amount)과 메모(memo)는 이번 범위에서 쓰지 않아 매핑하지 않는다. */
@Entity
@Table(name = "refund")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Refund extends BaseTimeEntity {

    /** 환불 사유 유형. 직접 처리(A-35)는 MIN_PAX_NOT_MET을 받지 않는다. */
    public enum ReasonType { CUSTOMER, AGENCY, MIN_PAX_NOT_MET, ETC }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "reservation_id", nullable = false, updatable = false)
    private long reservationId;
    @Enumerated(EnumType.STRING)
    @Column(name = "reason_type", nullable = false, updatable = false, length = 20)
    private ReasonType reasonType;
    @Column(name = "paid_total", nullable = false, updatable = false)
    private long paidTotal;
    @Column(name = "cancel_fee", nullable = false, updatable = false)
    private long cancelFee;
    @Column(name = "refund_amount", nullable = false, updatable = false)
    private long refundAmount;
    @Column(name = "refund_bank", length = 50)
    private String refundBank;
    @Column(name = "refund_account", length = 50)
    private String refundAccount;
    @Column(name = "refund_holder", length = 50)
    private String refundHolder;
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 10)
    private RefundStatus status;
    @Column(name = "refunded_at")
    private Instant refundedAt;
    @Column(name = "processed_by")
    private Long processedBy;
    @Column(name = "created_by", updatable = false)
    private Long createdBy;
    @Column(name = "updated_by")
    private Long updatedBy;

    /** 이체 전의 대기 환불. 환불액은 받은 돈에서 수수료를 뺀 값이다(DB 제약도 같은 식). */
    public Refund(long reservationId, ReasonType reasonType, long paidTotal, long cancelFee, long adminId) {
        this.reservationId = reservationId;
        this.reasonType = reasonType;
        this.paidTotal = paidTotal;
        this.cancelFee = cancelFee;
        this.refundAmount = paidTotal - cancelFee;
        this.status = RefundStatus.PENDING;
        this.createdBy = adminId;
        this.updatedBy = adminId;
    }

    /** 이체를 마친 뒤 완료로 바꾼다. 계좌는 호출하는 쪽이 가린 값만 넘긴다. */
    public void complete(String bank, String maskedAccount, String maskedHolder, long adminId, Instant now) {
        this.status = RefundStatus.DONE;
        this.refundBank = bank;
        this.refundAccount = maskedAccount;
        this.refundHolder = maskedHolder;
        this.refundedAt = now;
        this.processedBy = adminId;
        this.updatedBy = adminId;
    }

    /** 카드 취소가 모두 끝나면 계좌 없이 완료한다. */
    public void completeCard(long adminId, Instant now) {
        complete(null, null, null, adminId, now);
    }
}
