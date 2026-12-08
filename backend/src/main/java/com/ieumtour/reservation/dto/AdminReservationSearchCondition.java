package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;

/** 관리자 예약 목록에서 주소 뒤에 받는 검색·필터 조건. */
public record AdminReservationSearchCondition(
        String q,
        List<ReservationStatus> status,
        List<PaymentStatus> paymentStatus,
        @Positive(message = "상품 번호는 양수여야 합니다.") Long productId,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate departureDateFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate departureDateTo,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate requestedAtFrom,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate requestedAtTo,
        List<ReservationChannel> channel) {}
