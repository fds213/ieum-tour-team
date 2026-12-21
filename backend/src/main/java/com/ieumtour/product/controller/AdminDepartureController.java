package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminDeparture;
import com.ieumtour.product.dto.AdminDepartureBulkRequest;
import com.ieumtour.product.dto.AdminDepartureBulkResponse;
import com.ieumtour.product.dto.AdminDepartureCancelRequest;
import com.ieumtour.product.dto.AdminDepartureCancelResult;
import com.ieumtour.product.dto.AdminDepartureListItem;
import com.ieumtour.product.dto.AdminDepartureSaveRequest;
import com.ieumtour.product.dto.AdminDepartureSaveResponse;
import com.ieumtour.product.dto.AdminDepartureStatusRequest;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.service.AdminDepartureService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 화면의 출발일 관리 API(A-20·A-21·A-22·A-24). 명세: docs/api/product.md 3장.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}). 여기서 따로 확인하지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class AdminDepartureController {

    private final AdminDepartureService adminDepartureService;

    /** 한 상품의 한 달 치 출발건(A-20 목록·달력): {@code ?productId=301&month=2026-12&status=OPEN&status=CLOSED}. 달은 YYYY-MM만(#114). */
    @GetMapping("/api/admin/departures")
    public ApiResponse<List<AdminDepartureListItem>> list(
            @RequestParam @Positive long productId,
            @RequestParam @Pattern(regexp = "[0-9]{4}-(0[1-9]|1[0-2])", message = "달은 YYYY-MM 형식으로 입력해 주세요.")
            String month,
            @RequestParam(name = "status", required = false) List<DepartureStatus> statuses) {
        return ApiResponse.ok(adminDepartureService.getDepartures(productId, YearMonth.parse(month), statuses));
    }

    /** 출발건 하나(A-21 수정 양식 채우기). */
    @GetMapping("/api/admin/departures/{id}")
    public ApiResponse<AdminDeparture> get(@PathVariable @Positive long id) {
        return ApiResponse.ok(adminDepartureService.getDeparture(id));
    }

    /** 출발건 상태 바꾸기(A-20): {@code { "fromStatus": "OPEN", "status": "GUARANTEED" }}. 응답 data는 null. */
    @PatchMapping("/api/admin/departures/{id}/status")
    public ApiResponse<Void> changeStatus(
            @PathVariable @Positive long id, @Valid @RequestBody AdminDepartureStatusRequest request) {
        adminDepartureService.changeStatus(id, request);
        return ApiResponse.ok();
    }

    /** 출발건 행사취소(A-24): {@code { "fromStatus": "OPEN", "reasonType": "MIN_PAX_NOT_MET", "confirmationDate": "2026-12-22" }}. */
    @PostMapping("/api/admin/departures/{id}/cancel")
    public ApiResponse<AdminDepartureCancelResult> cancel(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminDepartureCancelRequest request) {
        return ApiResponse.ok(adminDepartureService.cancel(id, request, admin.getId()));
    }

    /** 출발일 등록(A-21). 첫 상태는 준비중. 등록한 관리자는 로그인 정보에서 꺼낸다. */
    @PostMapping("/api/admin/departures")
    public ApiResponse<AdminDepartureSaveResponse> create(
            @AuthenticationPrincipal LoginAdmin admin, @Valid @RequestBody AdminDepartureSaveRequest request) {
        return ApiResponse.ok(adminDepartureService.create(request, admin.getId()));
    }

    /** 출발일 일괄 등록(A-22). 같은 요청 키의 재시도는 처음 만든 번호를 돌려주고, 내용이 다르면 409. */
    @PostMapping("/api/admin/departures/bulk")
    public ApiResponse<AdminDepartureBulkResponse> createBulk(
            @AuthenticationPrincipal LoginAdmin admin, @Valid @RequestBody AdminDepartureBulkRequest request) {
        return ApiResponse.ok(adminDepartureService.createBulk(request, admin.getId()));
    }

    /** 출발일 수정(A-21). 본문은 등록과 같고 productId는 무시한다. 응답 data는 null. */
    @PutMapping("/api/admin/departures/{id}")
    public ApiResponse<Void> update(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminDepartureSaveRequest request) {
        adminDepartureService.update(id, request, admin.getId());
        return ApiResponse.ok();
    }
}
