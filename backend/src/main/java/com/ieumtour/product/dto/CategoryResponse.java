package com.ieumtour.product.dto;

import java.util.List;

/**
 * {@code GET /api/categories}의 한 칸 (product.md C-50, 명세의 {@code Category}). 하위 카테고리의 {@code children}은 언제나 빈 목록이다.
 */
public record CategoryResponse(long id, String name, List<CategoryResponse> children) {}
