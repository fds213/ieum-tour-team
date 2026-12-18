package com.ieumtour.product.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/** A-15 1인실 저장 요청. 소수나 1억 원을 초과하는 금액은 변환 전에 거절한다. */
public record AdminSingleRoomOptionRequest(
        @NotBlank String name,
        @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0) @Max(value = 100_000_000, message = "1인실 추가요금은 1억 원까지 입력해 주세요.")
        BigDecimal price,
        @NotNull Boolean visible) {}
