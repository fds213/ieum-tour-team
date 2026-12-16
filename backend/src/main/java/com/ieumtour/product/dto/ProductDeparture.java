package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 고객 상품 상세의 출발건 하나 (product.md C-04 출발일). 남은 자리·예약 가능 여부는 서버가 계산해 보낸다.
 *
 * @param prices {@code ADULT}·{@code CHILD}·{@code INFANT} 순
 * @param bookedTravelers 홈페이지 신청인 활성 예약의 여행자 수(유아 포함, #407). 예약이 없으면 0
 * @param minPax 최소 출발 인원
 */
public record ProductDeparture(
        long id,
        LocalDate departureDate,
        LocalDate returnDate,
        LocalTime startTime,
        String departurePlace,
        String flightInfo,
        DepartureStatus status,
        Integer remainingPax,
        boolean bookable,
        OffsetDateTime bookingDeadline,
        List<DeparturePriceResponse> prices,
        int bookedTravelers,
        int minPax) {}
