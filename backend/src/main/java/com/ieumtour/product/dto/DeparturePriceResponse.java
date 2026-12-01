package com.ieumtour.product.dto;

import com.ieumtour.product.entity.AgeType;

/** 출발건의 연령별 1인 가격 (product.md C-04 출발일, 명세의 {@code DeparturePrice}). */
public record DeparturePriceResponse(AgeType ageType, long price, String ageRuleText) {}
