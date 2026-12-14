package com.ieumtour.product.dto;

import com.ieumtour.product.entity.ProductStatus;
import jakarta.validation.constraints.NotNull;

/** 목록·수정 화면에서 본 판매상태와 바꿀 판매상태(A-10·A-11). */
public record AdminProductStatusRequest(@NotNull ProductStatus fromStatus, @NotNull ProductStatus status) {}
