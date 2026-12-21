package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.RegionType;
import java.time.YearMonth;
import java.util.List;

/**
 * 고객 상품 상세 (product.md C-04). 출발건은 달마다 {@code GET /api/products/{id}/departures}로 따로 부른다.
 *
 * @param minPrice 예약할 수 있는 출발건의 성인 1인 최저가. 없으면 {@code null}
 * @param departureMonths 예약할 수 있는 출발건이 있는 달, 이른 순
 * @param singleRoomOption 노출 중인 1인실 옵션. 미설정 또는 숨김이면 {@code null}
 */
public record ProductDetail(
        long id,
        String productCode,
        String name,
        String summary,
        long categoryId,
        RegionType regionType,
        String countryRegion,
        int nights,
        int days,
        Long minPrice,
        DepositType depositType,
        Long depositAmount,
        Integer depositRate,
        int balanceDueDays,
        String highlightsHtml,
        String detailHtml,
        String includedHtml,
        String excludedHtml,
        String noticeHtml,
        String cancelPolicyHtml,
        List<ProductImageResponse> images,
        List<ProductItineraryResponse> itineraries,
        List<YearMonth> departureMonths,
        SingleRoomOption singleRoomOption) {}
