package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;
import java.time.LocalDate;

/**
 * 고객 상품 목록의 한 줄 (product.md C-02).
 *
 * @param thumbnailUrl 대표(THUMBNAIL) 이미지 중 노출순서가 가장 앞선 것. 없으면 {@code null}
 * @param minPrice 예약할 수 있는 출발건의 성인 1인 최저가. 없으면 {@code null}
 * @param nextDepartureDate 예약할 수 있는 출발건 중 가장 이른 출발일
 * @param guaranteed 출발확정이면서 예약할 수 있는 출발건이 있다
 */
public record ProductListItem(
        long id,
        String productCode,
        String name,
        String summary,
        String thumbnailUrl,
        ProductType productType,
        RegionType regionType,
        String countryRegion,
        int nights,
        int days,
        Long minPrice,
        LocalDate nextDepartureDate,
        boolean guaranteed) {}
