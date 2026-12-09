package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import jakarta.validation.constraints.NotNull;

/** 출발건 상태 바꾸기 (A-20). fromStatus는 화면이 본 지금 상태 — 서버와 다르면 409. 바꿀 수 있는 상태인지는 Service가 본다. */
public record AdminDepartureStatusRequest(@NotNull DepartureStatus fromStatus, @NotNull DepartureStatus status) {}
