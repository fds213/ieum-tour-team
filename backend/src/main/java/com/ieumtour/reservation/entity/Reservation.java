package com.ieumtour.reservation.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.entity.Product;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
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
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "reservation")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Reservation extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "member_id", updatable = false)
    private Long memberId;

    @Column(name = "reservation_no", nullable = false, unique = true, length = 16)
    private String reservationNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "departure_id", nullable = false)
    private Departure departure;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 10)
    private ReservationChannel channel;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_plan", nullable = false, length = 10)
    private PaymentPlan paymentPlan;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20, updatable = false)
    private PaymentMethod paymentMethod;

    @Column(name = "booker_name", nullable = false, length = 50)
    private String bookerName;

    @Column(name = "booker_phone", nullable = false, length = 11)
    private String bookerPhone;

    @Column(name = "booker_email", nullable = false, length = 254)
    private String bookerEmail;

    @Column(name = "pax_adult", nullable = false)
    private int paxAdult;

    @Column(name = "pax_child", nullable = false)
    private int paxChild;

    @Column(name = "pax_infant", nullable = false)
    private int paxInfant;

    @Column(name = "occupied_seats")
    private Integer occupiedSeats;

    @Column(name = "total_amount", nullable = false)
    private long totalAmount;

    @Column(name = "deposit_amount", nullable = false)
    private long depositAmount;

    @Column(name = "deposit_due_at", nullable = false)
    private Instant depositDueAt;

    @Column(name = "balance_due_at")
    private Instant balanceDueAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReservationStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    private PaymentStatus paymentStatus;

    @Column(name = "customer_request", length = 500)
    private String customerRequest;

    @Column(name = "cash_receipt_requested")
    private Boolean cashReceiptRequested;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancel_requested_at")
    private Instant cancelRequestedAt;

    @Column(name = "cancel_reason", length = 500)
    private String cancelReason;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 미입금 해제 조건을 확인한 예약을 시스템이 취소한다. */
    public void cancelUnpaid() {
        status = ReservationStatus.CANCELLED;
        updatedBy = null;
    }

    /** 직접 취소·거절이나 여행완료·되돌리기로 예약상태를 바꾼다. 전이가 허용되는지는 호출하는 서비스가 먼저 확인한다. */
    public void changeStatus(ReservationStatus status, long adminId) {
        this.status = status;
        this.updatedBy = adminId;
    }

    /** 카드 승인으로 시스템이 바꾼 결제상태에는 관리자 번호를 남기지 않는다. */
    public void applyCardPayment(PaymentStatus paymentStatus) {
        this.paymentStatus = paymentStatus;
        updatedBy = null;
    }

    public void updatePaymentStatus(PaymentStatus paymentStatus, long adminId) {
        this.paymentStatus = paymentStatus;
        this.updatedBy = adminId;
    }

    /** 신청 때 잡은 좌석과 입금 상태는 유지하고 확정 시각과 담당자를 기록한다. */
    public void confirm(long adminId, Instant now) {
        status = ReservationStatus.CONFIRMED;
        confirmedAt = now;
        updatedBy = adminId;
    }

    /** 서버에서 검증한 웹 신청과 가격 스냅샷으로 처음 저장할 예약을 만든다. */
    public Reservation(ReservationSaveCommand command, Departure departure, Instant requestedAt, Long memberId,
                       PaymentMethod paymentMethod) {
        this.memberId = memberId;
        this.reservationNo = command.reservationNo();
        this.departure = departure;
        this.product = departure.getProduct();
        this.channel = ReservationChannel.WEB;
        this.paymentPlan = command.paymentPlan();
        this.paymentMethod = paymentMethod;
        this.bookerName = command.bookerName();
        this.bookerPhone = command.bookerPhone();
        this.bookerEmail = command.bookerEmail();
        for (var traveler : command.travelers()) {
            switch (traveler.ageType()) {
                case ADULT -> paxAdult++;
                case CHILD -> paxChild++;
                case INFANT -> paxInfant++;
            }
        }
        this.occupiedSeats = command.occupiedSeats();
        this.totalAmount = command.totalAmount();
        this.depositAmount = command.depositAmount();
        this.depositDueAt = command.depositDueAt();
        this.balanceDueAt = command.balanceDueAt();
        this.status = ReservationStatus.REQUESTED;
        this.paymentStatus = PaymentStatus.UNPAID;
        this.customerRequest = command.customerRequest();
        this.cashReceiptRequested = command.cashReceiptRequested();
        this.requestedAt = requestedAt;
    }
}
