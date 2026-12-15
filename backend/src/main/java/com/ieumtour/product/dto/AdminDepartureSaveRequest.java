package com.ieumtour.product.dto;

import com.ieumtour.product.entity.AgeType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 출발일 등록·수정 (product.md A-21). 수정은 productId를 무시한다. maxPax를 비우면(null) 인원 제한 없음(#110).
 * 칸 하나로 알 수 있는 것만 여기서 검사하고, 칸끼리 견주는 것(귀국일 ≥ 출발일, 정원 ≥ 최소,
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
        @NotNull @Min(1) @Digits(integer = 9, fraction = 0, message = "정수로 입력해 주세요.") BigDecimal minPax,
        @Min(1) @Digits(integer = 9, fraction = 0, message = "정수로 입력해 주세요.") BigDecimal maxPax,
        OffsetDateTime bookingDeadline,
        String adminNote,
        @NotEmpty List<@NotNull @Valid Price> prices) {

    // 인원도 Integer로 받으면 6.5가 오류 없이 6으로 잘리므로 가격(Price)처럼 소수 그대로 받아 거절하고 정수로 꺼낸다

    /** 최소 인원. */
    public int minPeople() {
        return minPax.intValueExact();
    }

    /** 최대 인원. 비면(인원 제한 없음) null. */
    public Integer maxPeople() {
        return maxPax == null ? null : maxPax.intValueExact();
    }

    /**
     * 연령별 1인 가격 한 줄. 금액을 Long으로 받으면 JSON의 65000.5가 오류 없이 65000으로 잘리므로,
     * 소수 그대로 받아 {@code @Digits}로 거절하고(칸 이름이 남는다) 원 단위 값은 {@link #won()}으로 꺼낸다.
     */
    public record Price(
            @NotNull AgeType ageType,
            @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 0, message = "원 단위 정수로 입력해 주세요.")
            @Max(value = 100_000_000, message = "1인 판매가는 1억 원까지 입력해 주세요.") BigDecimal price,
            @Positive @Digits(integer = 15, fraction = 0, message = "원 단위 정수로 입력해 주세요.") BigDecimal listPrice,
            @Size(max = 100) String ageRuleText) {

        /** 판매가(원). */
        public long won() {
            return price.longValueExact();
        }

        /** 정가(원). 없으면 null. */
        public Long listWon() {
            return listPrice == null ? null : listPrice.longValueExact();
        }
    }
}
