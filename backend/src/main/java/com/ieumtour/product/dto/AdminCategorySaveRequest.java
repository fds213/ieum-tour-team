package com.ieumtour.product.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * 카테고리 등록·수정 요청 (A-16, product.md 「A-16 카테고리 등록」). {@code parentId}가 {@code null}이면 최상위다. 관리자 번호는
 * 로그인 정보에서 받아 서비스에 따로 넘긴다.
 *
 * <p>{@code parentId}는 값이 {@code null}이어도 되지만 JSON에 칸은 꼭 있어야 한다({@code required = true}). 칸이 빠진 것과
 * {@code null}을 같게 읽으면, 수정에서 이름만 보낸 요청이 하위 카테고리를 최상위로 옮겨 버린다. 칸이 빠지면 JSON을 읽을 때 막혀
 * {@code 400 INVALID_INPUT}이 된다.
 */
public record AdminCategorySaveRequest(
        @NotBlank @Size(max = 50) String name,
        @JsonProperty(required = true) @Positive Long parentId,
        @NotNull Boolean visible) {}
