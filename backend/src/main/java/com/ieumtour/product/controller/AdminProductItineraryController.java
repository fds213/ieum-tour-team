package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.product.dto.AdminItineraryResponse;
import com.ieumtour.product.service.AdminProductItineraryService;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 화면의 일차별 일정 API(A-14). 명세: docs/api/product.md 「A-14 일정」.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}).
 */
@RestController
@RequiredArgsConstructor
public class AdminProductItineraryController {

    private final AdminProductItineraryService adminProductItineraryService;

    /** 일정 탭을 열 때 상품의 일정을 일차 순으로 읽는다. */
    @GetMapping("/api/admin/products/{id}/itineraries")
    public ApiResponse<List<AdminItineraryResponse>> list(@PathVariable @Positive long id) {
        return ApiResponse.ok(adminProductItineraryService.getItineraries(id));
    }
}
