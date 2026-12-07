package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.util.EnumSet;

/** 출발건 상태 바꾸기 (A-20). fromStatus는 화면이 본 지금 상태 — 서버와 다르면 409. */
public record AdminDepartureStatusRequest(@NotNull DepartureStatus fromStatus, @NotNull DepartureStatus status) {

    /** 이 API로 바꿀 수 있는 상태(OPEN·GUARANTEED·CLOSED)인가. 아니면 400 INVALID_INPUT. */
    @AssertTrue
    public boolean isTargetAllowed() {
        return status == null || EnumSet.of(DepartureStatus.OPEN, DepartureStatus.GUARANTEED, DepartureStatus.CLOSED)
                .contains(status);
    }
}
