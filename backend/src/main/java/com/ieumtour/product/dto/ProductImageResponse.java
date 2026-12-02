package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ImageType;

/** 상품 상세의 이미지 한 장 (product.md C-04). */
public record ProductImageResponse(ImageType imageType, String fileUrl, String altText) {}
