package com.ieumtour.product.dto;

import com.ieumtour.product.entity.AgeType;

/** 관리자 출발건의 연령별 1인 가격 (product.md A-21). C-04 가격 모양에 정가(listPrice)를 더했다. */
public record AdminDeparturePrice(AgeType ageType, long price, Long listPrice, String ageRuleText) {}
