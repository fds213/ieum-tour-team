package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import java.time.OffsetDateTime;

/** A-11 임시저장에 보관한 폼 값과 등록 후 연결된 상품 번호. */
public record AdminProductDraftResponse(
        long id,
        String productCode,
        String name,
        String summary,
        Long categoryId,
        ProductType productType,
        RegionType regionType,
        String countryRegion,
        Integer nights,
        Integer days,
        Integer defaultMinPax,
        Integer defaultMaxPax,
        DepositType depositType,
        Long depositAmount,
        Integer depositRate,
        Integer balanceDueDays,
        ProductStatus status,
        Boolean visible,
        Integer displayOrder,
        Long productId,
        OffsetDateTime updatedAt) {}
