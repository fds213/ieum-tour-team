package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.reservation.dto.AdminPaymentRequest;
import com.ieumtour.reservation.dto.AdminPaymentResult;
import com.ieumtour.reservation.service.AdminPaymentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/reservations/{id}/payments")
@RequiredArgsConstructor
public class AdminPaymentController {

    private final AdminPaymentService service;

    @PostMapping
    public ApiResponse<AdminPaymentResult> register(
            @PathVariable @Positive long id,
            @Valid @RequestBody AdminPaymentRequest.Register request,
            @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.register(id, request, admin.getId()));
    }

    @PatchMapping("/{paymentId}/void")
    public ApiResponse<AdminPaymentResult> voidPayment(
            @PathVariable @Positive long id, @PathVariable @Positive long paymentId,
            @Valid @RequestBody AdminPaymentRequest.Void request,
            @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.voidPayment(id, paymentId, request.reason(), admin.getId()));
    }
}
