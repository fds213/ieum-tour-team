package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.reservation.dto.MemberReservationItem;
import com.ieumtour.reservation.dto.ReservationDetail;
import com.ieumtour.reservation.service.ReservationDetailService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/me/reservations")
@RequiredArgsConstructor
public class MemberReservationController {

    private final ReservationDetailService reservations;

    /** 내 예약(C-23)은 신청 시각 최신순만 받는다. */
    @GetMapping
    public ApiResponse<PagedModel<MemberReservationItem>> list(
            @AuthenticationPrincipal LoginMember login, Pageable pageable, HttpServletRequest request) {
        String[] sort = request.getParameterValues("sort");
        if (sort != null && (sort.length != 1 || !"requestedAt,desc".equals(sort[0]))) {
            throw BusinessException.invalidField("sort", "내 예약은 신청 시각 최신순으로만 볼 수 있습니다.");
        }
        return ApiResponse.ok(new PagedModel<>(reservations.getMemberReservations(login.id(), pageable)));
    }

    /** 마이페이지에서 연 상세(C-13)는 회원 세션으로만 조회한다. */
    @GetMapping("/{reservationNo}")
    public ApiResponse<ReservationDetail> detail(
            @AuthenticationPrincipal LoginMember login, @PathVariable String reservationNo) {
        return ApiResponse.ok(reservations.getMemberDetail(login.id(), reservationNo));
    }
}
