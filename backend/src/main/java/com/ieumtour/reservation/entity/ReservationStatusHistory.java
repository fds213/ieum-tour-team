package com.ieumtour.reservation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "reservation_status_history")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationStatusHistory {

    public enum Field { STATUS, PAYMENT_STATUS }

    public enum Actor { CUSTOMER, ADMIN, SYSTEM }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private Reservation reservation;

    @Enumerated(EnumType.STRING)
    @Column(name = "field", nullable = false, length = 20)
    private Field field;

    @Column(name = "from_value", length = 20)
    private String fromValue;

    @Column(name = "changed_by_id")
    private Long changedById;

    /** 관리자가 예약상태를 바꾼 이력. 사유는 고객에게 보이는 취소 사유와 구분해 여기에만 남긴다. */
    public ReservationStatusHistory(Reservation reservation, ReservationStatus previous, ReservationStatus next,
                                    String reason, long adminId, Instant now) {
        this.reservation = reservation;
        this.field = Field.STATUS;
        this.fromValue = previous.name();
        this.toValue = next.name();
        this.reason = reason;
        this.changedByType = Actor.ADMIN;
        this.changedById = adminId;
        this.createdAt = now;
    }

    /** 관리자가 결제상태를 바꾼 이력에 사유를 함께 남긴다. */
    public ReservationStatusHistory(Reservation reservation, PaymentStatus previous, PaymentStatus next,
                                    String reason, long adminId, Instant now) {
        this(reservation, previous, next, adminId, now);
        this.reason = reason;
    }

    @Column(name = "to_value", nullable = false, length = 20)
    private String toValue;

    @Column(name = "reason")
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "changed_by_type", nullable = false, length = 10)
    private Actor changedByType;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    /** 예약접수에서 확정된 순간과 사유를 관리자 이력에 남긴다. */
    public ReservationStatusHistory(Reservation reservation, String reason, long adminId) {
        this.reservation = reservation;
        this.field = Field.STATUS;
        this.fromValue = ReservationStatus.REQUESTED.name();
        this.toValue = ReservationStatus.CONFIRMED.name();
        this.reason = reason;
        this.changedByType = Actor.ADMIN;
        this.changedById = adminId;
        this.createdAt = reservation.getConfirmedAt();
    }

    /** 카드 승인 이력에는 관리자가 없다. */
    public ReservationStatusHistory(Reservation reservation, PaymentStatus previous, PaymentStatus next, Instant now) {
        this.reservation = reservation;
        this.field = Field.PAYMENT_STATUS;
        this.fromValue = previous.name();
        this.toValue = next.name();
        this.changedByType = Actor.SYSTEM;
        this.createdAt = now;
    }

    /** 관리자가 입금을 처리해 바뀐 결제상태를 기록한다. */
    public ReservationStatusHistory(Reservation reservation, PaymentStatus previous, PaymentStatus next,
                                    long adminId, Instant now) {
        this(reservation, previous, next, now);
        this.changedByType = Actor.ADMIN;
        this.changedById = adminId;
    }

    /** 첫 입금 기한 경과로 취소한 이력에는 관리자 번호를 두지 않는다. */
    public static ReservationStatusHistory unpaidRelease(Reservation reservation, Instant now) {
        var history = new ReservationStatusHistory();
        history.reservation = reservation;
        history.field = Field.STATUS;
        history.fromValue = ReservationStatus.REQUESTED.name();
        history.toValue = ReservationStatus.CANCELLED.name();
        history.reason = "첫 입금 기한 경과";
        history.changedByType = Actor.SYSTEM;
        history.createdAt = now;
        return history;
    }

    /** 고객 신청의 첫 상태 이력을 신청 시각으로 남긴다. */
    public ReservationStatusHistory(Reservation reservation) {
        this.reservation = reservation;
        this.field = Field.STATUS;
        this.toValue = ReservationStatus.REQUESTED.name();
        this.changedByType = Actor.CUSTOMER;
        this.createdAt = reservation.getRequestedAt();
    }
}
