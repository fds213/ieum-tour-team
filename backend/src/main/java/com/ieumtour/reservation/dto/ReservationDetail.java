package com.ieumtour.reservation.dto;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/** 신청 완료와 비회원 조회에 공통으로 쓰는 고객 예약 상세 응답. */
public record ReservationDetail(
        String reservationNo,
        ReservationStatus status,
        PaymentStatus paymentStatus,
        PaymentPlan paymentPlan,
        PaymentMethod paymentMethod,
        OffsetDateTime requestedAt,
        OffsetDateTime confirmedAt,
        OffsetDateTime cancelRequestedAt,
        String cancelReason,
        boolean cancelable,
        Departure departure,
        int paxAdult,
        int paxChild,
        int paxInfant,
        long totalAmount,
        long depositAmount,
        long paidAmount,
        OffsetDateTime depositDueAt,
        OffsetDateTime balanceDueAt,
        NextPayment nextPayment,
        CardPayment cardPayment,
        List<PaymentSummary> payments,
        String bookerName,
        String bookerPhone,
        String bookerEmail,
        String customerRequest,
        List<Traveler> travelers,
        List<Option> options,
        String cancelPolicyHtml
) {
    public record Departure(
            long id, long productId, String productName, String thumbnailUrl, int nights, int days,
            LocalDate departureDate, LocalDate returnDate, LocalTime startTime, String departurePlace, String flightInfo
    ) { }

    public record Traveler(AgeType ageType, String name, LocalDate birthDate, Gender gender, long price) { }

    public record NextPayment(Payment.Type paymentType, long amount, OffsetDateTime dueAt) { }

    public record CardPayment(PayBy payBy, State state) {
        public enum PayBy { RESERVATION_TOKEN, MEMBER_SESSION }
        public enum State { CONFIRMING, CHECK_REQUIRED, NONE, CLOSED, UNAVAILABLE, PAYABLE }
    }

    public record PaymentSummary(Payment.Type paymentType, long amount, OffsetDateTime paidAt) { }

    public record Option(String name, int qty, long price, long amount) { }
}
