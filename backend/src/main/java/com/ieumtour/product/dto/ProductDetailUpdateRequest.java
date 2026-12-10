package com.ieumtour.product.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 상품 상세내용 저장 요청 (A-12, product.md 「A-12 상품 상세내용 수정」). 관리자 번호는 로그인 정보에서 받아 서비스에 따로 넘긴다.
 *
 * <p>여섯 칸 모두 값은 {@code null}이어도 되지만(그 칸을 비운다) JSON에 칸은 꼭 있어야 한다({@code required = true}). 칸이 빠진 것을
 * {@code null}로 읽으면, 몇 칸만 보낸 요청이 나머지 칸을 지워 버린다. 칸이 빠지면 JSON을 읽을 때 막혀 {@code 400 INVALID_INPUT}이 된다.
 */
public record ProductDetailUpdateRequest(
        @JsonProperty(required = true) String highlightsHtml,
        @JsonProperty(required = true) String detailHtml,
        @JsonProperty(required = true) String includedHtml,
        @JsonProperty(required = true) String excludedHtml,
        @JsonProperty(required = true) String noticeHtml,
        @JsonProperty(required = true) String cancelPolicyHtml) {}
