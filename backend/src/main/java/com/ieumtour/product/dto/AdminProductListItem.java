package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 관리자 상품 목록의 한 줄 (product.md A-10).
 *
 * @param categoryPath "국내여행 › 제주"
 * @param minPrice 예약할 수 있는 출발건의 성인 최저가 — 상품의 판매상태·노출은 따지지 않는다
 */
public record AdminProductListItem(
        long id,
        String productCode,
        String name,
        long categoryId,
        String categoryPath,
        ProductType productType,
        RegionType regionType,
        int nights,
        int days,
        ProductStatus status,
        boolean visible,
        int displayOrder,
        Long minPrice,
        LocalDate nextDepartureDate,
        OffsetDateTime updatedAt) {}
