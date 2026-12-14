package com.ieumtour.product.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ieumtour.product.entity.ImageType;

/** A-13 배치 저장 배열의 한 장. 파일 주소는 받지 않는다. */
public record AdminProductImageRequest(
        Long id, ImageType imageType, @JsonProperty(required = true) String altText) {}
