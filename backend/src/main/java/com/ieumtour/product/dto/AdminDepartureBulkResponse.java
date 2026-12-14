package com.ieumtour.product.dto;

import java.util.List;

/** 출발일 일괄 등록 결과 (product.md A-22) — 만든 출발건 번호, 보낸 줄 순서대로. */
public record AdminDepartureBulkResponse(List<Long> ids) {}
