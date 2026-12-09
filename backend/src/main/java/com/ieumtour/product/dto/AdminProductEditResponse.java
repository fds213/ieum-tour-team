package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepositType;
import com.ieumtour.product.entity.ProductStatus;
import com.ieumtour.product.entity.ProductType;
import com.ieumtour.product.entity.RegionType;

/** 상품 편집 조회(A-11·A-12)에 쓰는 기본정보와 상세내용. */
public record AdminProductEditResponse(
        long id,
        String productCode,
        String name,
        String summary,
        long categoryId,
        ProductType productType,
        RegionType regionType,
        String countryRegion,
        int nights,
        int days,
        int defaultMinPax,
        Integer defaultMaxPax,
        DepositType depositType,
        Long depositAmount,
        Integer depositRate,
        int balanceDueDays,
        ProductStatus status,
        boolean visible,
        int displayOrder,
        String highlightsHtml,
        String detailHtml,
        String includedHtml,
        String excludedHtml,
        String noticeHtml,
        String cancelPolicyHtml) {}
