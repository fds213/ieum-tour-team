package com.ieumtour.product.dto;

import com.ieumtour.product.entity.AgeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 출발일 등록·수정 (product.md A-21). 수정은 productId를 무시한다.
 * 칸 하나로 알 수 있는 것만 여기서 검사하고, 칸끼리 견주는 것(귀국일 ≥ 출발일, 정원 ≥ 최소, 네이버 몫 ≤ 정원,
 * 정가 > 판매가, 성인 가격 하나)은 Service가 본다.
 */
public record AdminDepartureSaveRequest(
        @Positive Long productId,
        @Size(max = 50) String departureCode,
        @NotNull LocalDate departureDate,
        @NotNull LocalDate returnDate,
        LocalTime startTime,
        @Size(max = 100) String departurePlace,
        @Size(max = 300) String flightInfo,
        @NotNull @Min(1) Integer minPax,
        @NotNull @Min(1) Integer maxPax,
        @PositiveOrZero Integer naverQuota,
        OffsetDateTime bookingDeadline,
        String adminNote,
        @NotEmpty List<@NotNull @Valid Price> prices) {

    /** 연령별 1인 가격 한 줄. */
    public record Price(
            @NotNull AgeType ageType,
            @NotNull @PositiveOrZero Long price,
            @Positive Long listPrice,
            @Size(max = 100) String ageRuleText) {}
}
