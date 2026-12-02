package com.ieumtour.product.dto;

import java.util.List;

/** {@code GET /api/admin/categories}의 한 칸 (product.md A-10, A-16). 숨긴 카테고리도 담는다. */
public record AdminCategory(long id, String name, boolean visible, int displayOrder, List<AdminCategory> children) {}
