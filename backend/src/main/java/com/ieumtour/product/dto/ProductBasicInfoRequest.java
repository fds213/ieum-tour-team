package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 관리자 상품 기본정보 (A-11). 관리자 번호는 로그인 정보에서 받아 서비스에 따로 전달한다.
 * 기본 최대 인원은 비울 수 있다(null = 인원 제한 없음, #95). 값이 있으면 1 이상이고 최소 인원 이상이다(서비스가 확인).
 */
public record ProductBasicInfoRequest(
        @NotBlank @Size(max = 30) String productCode,
        @NotBlank @Size(max = 200) String name,
        @Size(max = 300) String summary,
        @NotNull @Positive Long categoryId,
        @NotNull ProductType productType,
        @NotNull RegionType regionType,
        @Size(max = 100) String countryRegion,
        @NotNull @PositiveOrZero Integer nights,
        @NotNull @Positive Integer days,
        @NotNull @Positive Integer defaultMinPax,
        @Positive Integer defaultMaxPax,
        @NotNull DepositType depositType,
        @PositiveOrZero Long depositAmount,
        @Min(1) @Max(100) Integer depositRate,
        @NotNull @PositiveOrZero Integer balanceDueDays,
        @NotNull ProductStatus status,
        @NotNull Boolean visible,
        Integer displayOrder,
        Long draftId) {}
