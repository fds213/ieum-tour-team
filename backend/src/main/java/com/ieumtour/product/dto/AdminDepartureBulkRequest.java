package com.ieumtour.product.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * 출발일 일괄 등록 (product.md A-22). 줄마다 A-21 등록과 같은 모양이고, 줄의 {@code productId}는 보지 않는다.
 *
 * @param requestId 같은 미리 보기의 재시도는 같은 값. 같은 키·같은 내용이면 처음 결과를, 다른 내용이면 409
 * @param openNow 참이면 모두 모객중, 비우거나 거짓이면 모두 준비중
 */
public record AdminDepartureBulkRequest(
        @NotNull UUID requestId,
        @NotNull @Positive Long productId,
        Boolean openNow,
        @NotNull @Size(min = 1, max = 366) List<@NotNull @Valid AdminDepartureSaveRequest> departures) {}
