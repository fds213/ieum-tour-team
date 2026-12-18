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
@Table(name = "card_payment_attempt")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CardPaymentAttempt extends BaseTimeEntity {
    public enum Status { READY, CONFIRMING, CHECK_REQUIRED, APPROVED, FAILED, EXPIRED }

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
}
