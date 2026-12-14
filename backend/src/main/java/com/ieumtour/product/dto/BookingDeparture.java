package com.ieumtour.product.dto;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;

/**
 * 예약 신청서(C-10)용 출발건 하나와 그 상품 (#115, reservation.md C-10 신청서용 출발건).
 * 출발건 칸은 {@link ProductDeparture}와 같다. {@code paymentPlans}·{@code paymentLimitAmount}는 예약 쪽이 덧붙인다.
 *
 * @param productType 신청서가 체험({@code ACTIVITY})의 면책·건강 안내를 보일지 가른다(#285)
 * @param remainingPax 최대 인원이 비면(인원 제한 없음) {@code null}, 자리가 없으면 0
 * @param prices {@code ADULT}·{@code CHILD}·{@code INFANT} 순
 * @param singleRoomOption 지금 고를 수 있는 1인실. 없거나 판매를 멈췄으면 {@code null}
 */
public record BookingDeparture(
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
        long productId,
        String productName,
        ProductType productType,
        String thumbnailUrl,
        RegionType regionType,
        int nights,
        int days,
        DepositType depositType,
        Long depositAmount,
        Integer depositRate,
        int balanceDueDays,
        SingleRoomOption singleRoomOption) {}
