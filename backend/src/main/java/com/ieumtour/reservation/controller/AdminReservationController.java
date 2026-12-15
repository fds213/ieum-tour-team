package com.ieumtour.reservation.controller;

import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.response.ApiResponse.FieldErrorDetail;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.reservation.dto.AdminReservationDetailResponse;
import com.ieumtour.reservation.dto.AdminReservationListItem;
import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.dto.AdminReservationStatusRequest;
import com.ieumtour.reservation.dto.AdminReservationStatusResponse;
import com.ieumtour.reservation.service.AdminReservationDetailService;
import com.ieumtour.reservation.service.AdminReservationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.beans.PropertyEditorSupport;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.StringUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminReservationController {

    private static final DateTimeFormatter DATE_FILTER_FORMAT = new DateTimeFormatterBuilder()
            .appendValue(ChronoField.YEAR, 4).appendLiteral('-')
            .appendValue(ChronoField.MONTH_OF_YEAR, 2).appendLiteral('-')
            .appendValue(ChronoField.DAY_OF_MONTH, 2)
            .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private final AdminReservationService service;
    private final AdminReservationDetailService detailService;

    /** A-30에서 받은 예약 ID로 관리자 상세(A-31)를 읽는다. */
    @GetMapping("/api/admin/reservations/{id}")
    public ApiResponse<AdminReservationDetailResponse> detail(@PathVariable long id) {
        return ApiResponse.ok(detailService.getDetail(id));
    }

    /** A-31에서 확인한 예약상태와 처리 사유를 받는다. 예약접수에서 확정할 때만 결제상태도 받는다. */
    @PatchMapping("/api/admin/reservations/{id}/status")
    public ApiResponse<AdminReservationStatusResponse> changeStatus(
            @PathVariable @Positive long id, @Valid @RequestBody AdminReservationStatusRequest request,
            @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.changeStatus(id, request, admin.getId()));
    }

    /** A-30 날짜 필터에서 YYYY-MM-DD 형식과 실제 달력 날짜를 확인한다. 빈 값은 조건에서 뺀다. */
    @InitBinder("adminReservationSearchCondition")
    void bindDateFilters(WebDataBinder binder) {
        binder.registerCustomEditor(LocalDate.class, new PropertyEditorSupport() {
            /** 잘못된 날짜를 기존 필드 입력 오류로 전달한다. */
            @Override
            public void setAsText(String text) {
                try {
                    setValue(StringUtils.hasText(text) ? LocalDate.parse(text, DATE_FILTER_FORMAT) : null);
                } catch (DateTimeParseException e) {
                    throw new IllegalArgumentException("날짜는 YYYY-MM-DD 형식으로 입력해 주세요.", e);
                }
            }
        });
    }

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
