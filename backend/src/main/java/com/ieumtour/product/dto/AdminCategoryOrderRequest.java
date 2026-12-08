package com.ieumtour.product.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;

/**
 * 카테고리 순서 바꾸기 요청 (A-16, product.md 「A-16 카테고리 순서 바꾸기」). {@code parentId}가 비면 최상위끼리다.
 * {@code categoryIds}는 그 단계의 카테고리 번호를 새 순서대로 모두 담는다.
 */
public record AdminCategoryOrderRequest(
        @Positive Long parentId,
        @NotEmpty List<@NotNull @Positive Long> categoryIds) {}
