package com.ieumtour.product.dto;

import java.time.OffsetDateTime;

/** A-11 임시저장 번호와 마지막으로 저장한 시각. */
public record AdminProductDraftSaveResponse(long id, OffsetDateTime updatedAt) {}
