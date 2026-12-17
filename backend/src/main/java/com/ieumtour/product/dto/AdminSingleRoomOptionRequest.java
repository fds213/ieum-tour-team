package com.ieumtour.product.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;

/** A-15 1인실 저장 요청. 소수나 bigint 범위를 벗어나는 금액은 변환 전에 거절한다. */
public record AdminSingleRoomOptionRequest(
        @NotBlank String name,
        @NotNull @PositiveOrZero @Digits(integer = 19, fraction = 0) @DecimalMax("9223372036854775807")
        BigDecimal price,
        @NotNull Boolean visible) {}
