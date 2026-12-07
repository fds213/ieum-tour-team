package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.product.dto.AdminDepartureListItem;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.service.AdminDepartureService;
import jakarta.validation.constraints.Positive;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 화면의 출발일 관리 API(A-20·A-21). 명세: docs/api/product.md 3장.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}). 여기서 따로 확인하지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class AdminDepartureController {

    private final AdminDepartureService adminDepartureService;

    /** 한 상품의 한 달 치 출발건(A-20 목록·달력): {@code ?productId=301&month=2026-12&status=OPEN&status=CLOSED} */
    @GetMapping("/api/admin/departures")
    public ApiResponse<List<AdminDepartureListItem>> list(
            @RequestParam @Positive long productId,
            @RequestParam YearMonth month,
            @RequestParam(name = "status", required = false) List<DepartureStatus> statuses) {
        return ApiResponse.ok(adminDepartureService.getDepartures(productId, month, statuses));
    }
}
