package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.reservation.dto.AdminCardRefundResult;
import com.ieumtour.reservation.service.CardCancellationService;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminCardCancellationController {
    private final CardCancellationService service;

    /** A-35에서 아직 끝나지 않은 카드 취소를 처리한다. */
    @PostMapping("/api/admin/refunds/{id}/card-cancellations")
    public ApiResponse<AdminCardRefundResult> cancel(@PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.cancel(id, admin.getId()));
    }
}
