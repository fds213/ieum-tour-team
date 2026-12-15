package com.ieumtour.product.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.product.dto.AdminDepartureReservationItem;
import com.ieumtour.product.dto.AdminDepartureRoster;
import com.ieumtour.product.service.AdminDepartureRosterService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 출발건 상세·명단 API(A-23). 명세: docs/api/product.md 「A-23」 두 절.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}).
 */
@RestController
@RequiredArgsConstructor
public class AdminDepartureRosterController {

    private final AdminDepartureRosterService rosterService;

    /** 인쇄 명단(활성 여행자 전체)과 출발건 전체의 활성 예약 합계. */
    @GetMapping("/api/admin/departures/{id}/roster")
    public ApiResponse<AdminDepartureRoster> roster(@PathVariable @Positive long id) {
        return ApiResponse.ok(rosterService.getRoster(id));
    }

    /** 예약 목록 한 쪽: {@code ?page=0&size=20}. 순서는 정해 두어 sort를 보내면 400. */
    @GetMapping("/api/admin/departures/{id}/reservations")
    public ApiResponse<PagedModel<AdminDepartureReservationItem>> reservations(
            @PathVariable @Positive long id,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String sort) {
        if (sort != null) {
            throw BusinessException.invalidField("sort", "예약 목록은 신청 시각 순으로 표시합니다.");
        }
        return ApiResponse.ok(new PagedModel<>(rosterService.getReservations(id, page, size)));
    }
}
