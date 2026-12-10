package com.ieumtour.product.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** A-11에서 통째로 보관하는 기본정보. 빠진 칸과 null은 모두 빈 값으로 본다. */
public record AdminProductDraftSaveRequest(
        @Size(max = 30) String productCode,
        @Size(max = 200) String name,
        @Size(max = 300) String summary,
        @Positive Long categoryId,
        @Pattern(regexp = "PACKAGE|FREE|ACTIVITY", message = "상품 유형을 확인해 주세요.") String productType,
        @Pattern(regexp = "DOMESTIC|OVERSEAS", message = "여행 범위를 확인해 주세요.") String regionType,
        @Size(max = 100) String countryRegion,
        @PositiveOrZero Integer nights,
        @Positive Integer days,
        @Positive Integer defaultMinPax,
        @Positive Integer defaultMaxPax,
        @Pattern(regexp = "FIXED|RATE", message = "예약금 방식을 확인해 주세요.") String depositType,
        @PositiveOrZero Long depositAmount,
        @Min(1) @Max(100) Integer depositRate,
        @PositiveOrZero Integer balanceDueDays,
        @Pattern(regexp = "DRAFT|ON_SALE", message = "준비중 또는 판매중을 선택해 주세요.") String status,
        Boolean visible,
        Integer displayOrder) {

    /** 글 칸의 앞뒤 공백을 지우고, 남는 글자가 없으면 비운다. */
    public AdminProductDraftSaveRequest {
        productCode = stripToNull(productCode);
        name = stripToNull(name);
        summary = stripToNull(summary);
        countryRegion = stripToNull(countryRegion);
    }

    /** 비어 있거나 공백뿐인 글은 null로 통일한다. */
    private static String stripToNull(String value) {
        if (value == null) {
            return null;
        }
        String stripped = value.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
