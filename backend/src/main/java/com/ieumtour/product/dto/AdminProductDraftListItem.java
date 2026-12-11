package com.ieumtour.product.dto;

import java.time.OffsetDateTime;

/** A-11 임시저장 목록의 한 줄. 카테고리를 비우면 경로도 null이다. */
public record AdminProductDraftListItem(
        long id, String productCode, String name, String categoryPath, OffsetDateTime updatedAt) {}
