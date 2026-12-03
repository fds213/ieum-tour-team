package com.ieumtour.product.entity;

/** 상품 이미지 구분 `PRODUCT_IMAGE.image_type` (erd.md 3.3). */
public enum ImageType {
    /** 대표 이미지 — 목록의 그림은 이 중 순서가 가장 앞선 것 */
    THUMBNAIL,
    /** 상세 이미지 */
    GALLERY
}
