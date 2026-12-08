package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 관리자 출발건 하나 (product.md A-21 — 수정 양식 채우기). 출발일이 지났으면 status는 DEPARTED(모객중·출발확정·예약마감만).
 *
 * @param prices {@code ADULT}·{@code CHILD}·{@code INFANT} 순
 */
public record AdminDeparture(
        long id,
        long productId,
        String productCode,
        String productName,
        String departureCode,
        LocalDate departureDate,
        LocalDate returnDate,
        LocalTime startTime,
        String departurePlace,
        String flightInfo,
        int minPax,
        int maxPax,
        int naverQuota,
        int reservedPax,
        int remainingPax,
        boolean bookable,
        OffsetDateTime bookingDeadline,
        DepartureStatus status,
        String adminNote,
        List<AdminDeparturePrice> prices,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {}
