package com.ieumtour.reservation.controller;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.response.ApiResponse.FieldErrorDetail;
import com.ieumtour.reservation.dto.AdminReservationListItem;
import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.service.AdminReservationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminReservationController {

    private final AdminReservationService service;

    /** A-30 예약 목록을 검색한다. 관리자 로그인은 공통 보안 설정이 확인한다. */
    @GetMapping("/api/admin/reservations")
    public ResponseEntity<ApiResponse<?>> list(
            @Valid AdminReservationSearchCondition condition, BindingResult binding,
            Pageable pageable, HttpServletRequest request) {
        List<FieldErrorDetail> errors = new ArrayList<>();
        if (request.getParameterMap().containsKey("sort")) {
            errors.add(new FieldErrorDetail("sort", "예약 목록은 신청 시각 최신순으로 표시합니다."));
        }
        if (condition != null) {
            checkRange(errors, "departureDateTo", condition.departureDateFrom(), condition.departureDateTo());
            checkRange(errors, "requestedAtTo", condition.requestedAtFrom(), condition.requestedAtTo());
        }
        binding.getFieldErrors().forEach(error -> errors.add(new FieldErrorDetail(error.getField(),
                error.isBindingFailure() ? "입력 형식 또는 값이 올바르지 않습니다." : error.getDefaultMessage())));
        if (!errors.isEmpty()) {
            var code = CommonErrorCode.INVALID_INPUT;
            return ResponseEntity.badRequest().body(ApiResponse.fail(code.code(), code.message(), errors));
        }
        PagedModel<AdminReservationListItem> page = new PagedModel<>(service.getReservations(condition, pageable));
        return ResponseEntity.ok(ApiResponse.ok(page));
    }

    /** 시작일보다 앞선 종료일을 해당 입력 칸의 오류로 기록한다. */
    private static void checkRange(List<FieldErrorDetail> errors, String field, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            errors.add(new FieldErrorDetail(field, "종료일은 시작일보다 앞설 수 없습니다."));
        }
    }
}
