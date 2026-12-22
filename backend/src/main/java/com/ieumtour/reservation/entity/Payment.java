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

@Entity
@Table(name = "payment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Payment extends BaseTimeEntity {

    public enum Type { DEPOSIT, BALANCE, FULL, EXTRA }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "reservation_id", nullable = false, updatable = false)
    private long reservationId;
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, length = 10)
    private Type type;
    @Column(name = "method", nullable = false, length = 20)
    private String method = "BANK_TRANSFER";
    @Column(name = "amount", nullable = false)
    private long amount;

    @Column(name = "depositor_name")
    private String depositorName;
    @Column(name = "pg_tid", updatable = false)
    private String pgTid;
    @Column(name = "card_payment_attempt_id", updatable = false)
    private Long cardPaymentAttemptId;
    @Column(name = "paid_at", nullable = false)
    private Instant paidAt;
    @Column(name = "request_id", updatable = false)
    private UUID requestId;
    @Column(name = "recorded_by")
    private Long recordedBy;
    @Column(name = "voided_at")
    private Instant voidedAt;
    @Column(name = "voided_by")
    private Long voidedBy;
    @Column(name = "void_reason")
    private String voidReason;
    @Column(name = "created_by", updatable = false)
    private Long createdBy;
    @Column(name = "updated_by")
    private Long updatedBy;

    public Payment(long reservationId, Type type, long amount, String depositorName,
                   Instant paidAt, UUID requestId, long adminId) {
        this.reservationId = reservationId;
        this.type = type;
        this.amount = amount;
        this.depositorName = depositorName;
        this.paidAt = paidAt;
        this.requestId = requestId;
        this.recordedBy = adminId;
        this.createdBy = adminId;
        this.updatedBy = adminId;
    }

    /** 카드 입금은 주문과 업체 승인으로만 식별한다. */
    public Payment(CardPaymentAttempt order) {
        reservationId = order.getReservationId();
        type = order.getPaymentType();
        method = "CARD";
        amount = order.getAmount();
        paidAt = order.getApprovedAt();
        pgTid = order.getPaymentKey();
        cardPaymentAttemptId = order.getId();
    }

    public boolean matches(Type type, long amount, String depositorName, Instant paidAt) {
        return this.type == type && this.amount == amount
                && depositorName.equals(this.depositorName) && this.paidAt.equals(paidAt);
    }

    public void voidPayment(String reason, long adminId, Instant now) {
        this.voidReason = reason;
        this.voidedBy = adminId;
        this.voidedAt = now;
        this.updatedBy = adminId;
    }
}
