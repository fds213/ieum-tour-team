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
    private Long id;
    @Column(name = "reservation_id", nullable = false, updatable = false)
    private long reservationId;
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, length = 10)
    private Type type;
    @Column(nullable = false, length = 20)
    private String method = "BANK_TRANSFER";
    @Column(nullable = false)
    private long amount;

    private String depositorName;
    @Column(nullable = false)
    private Instant paidAt;
    @Column(updatable = false)
    private UUID requestId;
    private Long recordedBy;
    private Instant voidedAt;
    private Long voidedBy;
    private String voidReason;
    @Column(updatable = false)
    private Long createdBy;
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
