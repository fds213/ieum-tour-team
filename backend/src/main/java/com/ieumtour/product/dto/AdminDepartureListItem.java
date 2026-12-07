package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/** 관리자 출발일 목록·달력의 출발건 한 줄 (product.md A-20). 출발일이 지났으면 status는 DEPARTED. */
public record AdminDepartureListItem(
        long id,
        String departureCode,
        LocalDate departureDate,
        LocalDate returnDate,
        LocalTime startTime,
        String flightInfo,
        DepartureStatus status,
        int reservedPax,
        int minPax,
        int maxPax,
        int remainingPax,
        boolean bookable,
        long adultPrice,
        OffsetDateTime bookingDeadline) {}
