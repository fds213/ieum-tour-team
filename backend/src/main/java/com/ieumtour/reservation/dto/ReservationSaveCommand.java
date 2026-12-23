package com.ieumtour.reservation.dto;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** 고객 신청 서비스가 입력 검증과 가격 계산을 마친 뒤 넘기는 내부 저장 값. */
public record ReservationSaveCommand(
        String reservationNo, long departureId, PaymentPlan paymentPlan,
        String bookerName, String bookerPhone, String bookerEmail,
        long totalAmount, long depositAmount, Instant depositDueAt, Instant balanceDueAt,
        String customerRequest, boolean cashReceiptRequested, List<Traveler> travelers,
        int occupiedSeats) {

    /** 저장 도중 인원과 여행자 목록이 달라지지 않게 입력 목록을 복사한다. */
    public ReservationSaveCommand {
        travelers = List.copyOf(travelers);
        if (occupiedSeats < 0) {
            throw new IllegalArgumentException("확보 좌석 수는 0 이상이어야 합니다.");
        }
    }

    /** 검증을 마친 여행자 정보와 서버가 계산한 1인 가격. 연락처는 숫자만 남긴다. */
    public record Traveler(
            AgeType ageType, String name, LocalDate birthDate, Gender gender, String phone, String email, long price) {}
}
