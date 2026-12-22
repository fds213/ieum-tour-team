package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSessionFilter;
import com.ieumtour.reservation.dto.ReservationAccess;
import com.ieumtour.reservation.dto.ReservationBookingDeparture;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.dto.ReservationCreated;
import com.ieumtour.reservation.dto.ReservationDetail;
import com.ieumtour.reservation.dto.ReservationLookupRequest;
import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.reservation.service.ReservationAccessStore.IssuedToken;
import com.ieumtour.reservation.service.ReservationApplyService;
import com.ieumtour.reservation.service.ReservationApplyService.Applied;
import com.ieumtour.reservation.service.ReservationDepartureService;
import com.ieumtour.reservation.service.ReservationDetailService;
import com.ieumtour.reservation.service.ReservationLookupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 고객 예약 API. 명세: docs/api/reservation.md */
@RestController
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationApplyService applyService;
    private final ReservationAccessStore accessStore;
    private final ReservationDepartureService departureService;
    private final ReservationDetailService detailService;
    private final ReservationLookupService lookupService;

    /** 예약 신청서(C-10)에 필요한 출발건과 결제 조건을 돌려준다. */
    @GetMapping("/api/departures/{id}")
    public ApiResponse<ReservationBookingDeparture> getBookingDeparture(@PathVariable long id) {
        return ApiResponse.ok(departureService.getBookingDeparture(id));
    }

    /** 예약 신청(C-10). 비회원만 트랜잭션 밖에서 휴대폰 인증을 확인하고, 메모리의 조회 토큰은 DB 커밋 뒤 발급한다. */
    @PostMapping("/api/reservations")
    public ApiResponse<ReservationCreated> apply(
            @Valid @RequestBody ReservationCreateRequest request,
            @RequestAttribute(name = MemberSessionFilter.MEMBER_LOGIN, required = false) LoginMember login) {
        if (login == null) {
            applyService.verifyBookerPhone(request.bookerPhone());
        }
        Applied applied = applyService.apply(request, login);
        IssuedToken token = accessStore.issue(applied.reservationId());
        return ApiResponse.ok(new ReservationCreated(
                applied.reservationNo(), token.token(), KoreaTime.toApi(token.expiresAt())));
    }

    /** 조회 토큰을 확인하고 고객 예약 상세(C-11·C-13)를 돌려준다. */
    @GetMapping("/api/reservations/{reservationNo}")
    public ApiResponse<ReservationDetail> detail(
            @PathVariable String reservationNo,
            @RequestHeader(name = "X-Reservation-Token", required = false) String token) {
        return ApiResponse.ok(detailService.getDetail(reservationNo, token));
    }

    /** 비회원 예약 조회 확인(C-12). */
    @PostMapping("/api/reservations/lookup")
    public ApiResponse<ReservationAccess> lookup(@Valid @RequestBody ReservationLookupRequest request) {
        return ApiResponse.ok(lookupService.lookup(request));
    }
}
