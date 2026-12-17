package com.ieumtour.member.dto;

import com.ieumtour.product.entity.DepartureStatus;
import java.time.LocalDate;

/** 출발 임박 목록. 최대 인원이 없으면 제한 없이 받는다. */
public record DashboardDepartureItem(
        long id, String productName, LocalDate departureDate, DepartureStatus status,
        int reservedPax, int minPax, Integer maxPax) {}
