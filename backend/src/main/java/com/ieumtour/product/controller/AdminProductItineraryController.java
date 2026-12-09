package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminItineraryResponse;
import com.ieumtour.product.dto.AdminItinerarySaveRequest;
import com.ieumtour.product.service.AdminProductItineraryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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

    /**
     * 일정 탭의 모든 일차를 한 번에 저장한다(통째로 바꾸기). 로그인한 관리자를 수정자로 기록한다.
     * 주소의 {@code id}에 {@code @Positive}를 붙이지 않는다 — 붙이면 Spring이 메서드 검사로 바꿔 본문 오류 칸이
     * {@code days[1].title}이 아니라 {@code request}로 나간다(명세는 칸 이름을 요구). 0 이하 번호는 Service가 404로 돌려준다.
     */
    @PutMapping("/api/admin/products/{id}/itineraries")
    public ApiResponse<List<AdminItineraryResponse>> save(
            @PathVariable long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminItinerarySaveRequest request) {
        return ApiResponse.ok(adminProductItineraryService.saveItineraries(id, request, admin.getId()));
    }
}
