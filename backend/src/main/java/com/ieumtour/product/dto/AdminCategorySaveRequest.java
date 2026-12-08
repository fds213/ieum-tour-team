package com.ieumtour.product.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 카테고리 등록·수정 요청 (A-16, product.md 「A-16 카테고리 등록」). {@code parentId}가 비면 최상위다. 관리자 번호는 로그인 정보에서
 * 받아 서비스에 따로 넘긴다.
 */
public record AdminCategorySaveRequest(
        @NotBlank @Size(max = 50) String name,
        @Positive Long parentId,
        @NotNull Boolean visible) {}
