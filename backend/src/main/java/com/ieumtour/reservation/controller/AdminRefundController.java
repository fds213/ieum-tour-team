package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.reservation.dto.AdminRefundCompleteResult;
import com.ieumtour.reservation.dto.AdminRefundCreateResult;
import com.ieumtour.reservation.dto.AdminRefundRequest;
import com.ieumtour.reservation.dto.AdminRefundSummary;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.service.AdminCardRefundService;
import com.ieumtour.reservation.service.AdminRefundService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A-35 환불 API 세 개. 관리자 로그인은 공통 보안 설정이 확인한다. */
@RestController
@RequiredArgsConstructor
public class AdminRefundController {

    private final AdminCardRefundService registration;
    private final AdminRefundService service;

    /** 직접 취소·거절과 환불 등록. */
    @PostMapping("/api/admin/reservations/{id}/refunds")
    public ApiResponse<AdminRefundCreateResult> create(
            @PathVariable @Positive long id,
            @Valid @RequestBody AdminRefundRequest.Create request,
            @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(registration.create(id, request, admin.getId()));
    }

    /** 이체 완료 기록. */
    @PatchMapping("/api/admin/refunds/{id}")
    public ApiResponse<AdminRefundCompleteResult> complete(
            @PathVariable @Positive long id,
            @Valid @RequestBody AdminRefundRequest.Complete request,
            @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.complete(id, request, admin.getId()));
    }

    /** 환불 목록. 상태가 없으면 대기. */
    @GetMapping("/api/admin/refunds")
    public ApiResponse<PagedModel<AdminRefundSummary>> list(
            @RequestParam(defaultValue = "PENDING") RefundStatus status, Pageable pageable) {
        return ApiResponse.ok(new PagedModel<>(service.list(status, pageable)));
    }
}
