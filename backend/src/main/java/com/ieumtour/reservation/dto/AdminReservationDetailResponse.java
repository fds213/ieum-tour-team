package com.ieumtour.reservation.dto;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** 관리자 예약 상세 응답(A-31). */
public record AdminReservationDetailResponse(
        long id, String reservationNo, ReservationChannel channel, OffsetDateTime requestedAt,
        OffsetDateTime confirmedAt, ReservationStatus status, PaymentStatus paymentStatus, PaymentPlan paymentPlan,
        PaymentMethod paymentMethod, Departure departure, boolean infantOccupiesSeat, int paxAdult, int paxChild, int paxInfant,
        List<Traveler> travelers, String bookerName, String bookerPhone, String bookerEmail, String customerRequest,
        Boolean cashReceiptRequested, long totalAmount, long depositAmount, OffsetDateTime depositDueAt,
        OffsetDateTime balanceDueAt, List<ReservationOptionResponse> options, long paidAmount, long balanceAmount, List<PaymentItem> payments,
        List<CardPaymentItem> cardPayments, List<History> statusHistory, List<Memo> memos, String cancelPolicyHtml) {

    public record Departure(long id, long productId, String productName, LocalDate departureDate,
                            LocalDate returnDate, DepartureStatus status, Integer maxPax, int reservedPax) {}

    public record Traveler(AgeType ageType, String name, LocalDate birthDate, Gender gender,
                           String phone, String email, long price) {}

    public record PaymentItem(long id, Payment.Type paymentType, long amount, String depositorName,
                              OffsetDateTime paidAt, OffsetDateTime voidedAt, String voidReason) {}

    public record CardPaymentItem(String orderId, Payment.Type paymentType, long amount,
                                  CardPaymentAttempt.Status status, OffsetDateTime confirmStartedAt,
                                  OffsetDateTime approvedAt, String resultCode, OffsetDateTime reconciledAt,
                                  String reconciledByName, String reconcileReason) {}

    public record History(ReservationStatusHistory.Field field, String fromValue, String toValue,
                          ReservationStatusHistory.Actor changedByType, Long changedById, String changedByName,
                          String reason, OffsetDateTime createdAt) {}

    public record Memo(long id, long adminId, String adminName, String content, OffsetDateTime createdAt) {}
}
