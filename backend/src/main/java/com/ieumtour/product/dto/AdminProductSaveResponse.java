package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ProductStatus;

/** 상품 기본정보 저장 결과 (A-11). 새 상품 번호로 다음 탭을 연다. */
public record AdminProductSaveResponse(long id, String productCode, String name, ProductStatus status, boolean visible) {}
