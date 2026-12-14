package com.ieumtour.product.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ieumtour.product.entity.ImageType;
import java.util.List;

/** 편집을 시작한 목록과 저장할 목록. 두 목록 모두 표시 순서대로 보낸다. */
public record AdminProductImageRequest(List<Item> base, List<Item> images) {
    public record Item(Long id, ImageType imageType, @JsonProperty(required = true) String altText) {}
}
