package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.reservation.dto.AdminCardPaymentReconcileRequest;
import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.service.ReservationCardPaymentCheckService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminCardPaymentController {
    private final ReservationCardPaymentCheckService service;

    /** A-31에서 승인 결과를 모르는 주문을 다시 확인한다. */
    @PostMapping("/api/admin/reservations/{id}/card-payments/{orderId}/reconcile")
    public ApiResponse<CardPaymentResult> reconcile(@PathVariable @Positive long id, @PathVariable String orderId,
            @Valid @RequestBody AdminCardPaymentReconcileRequest request, @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.reconcile(id, orderId, request, admin.getId()));
    }
}
