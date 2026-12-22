package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSessionFilter;
import com.ieumtour.reservation.dto.CardPaymentOrder;
import com.ieumtour.reservation.service.ReservationCardPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ReservationCardPaymentController {
    private final ReservationCardPaymentService cards;

    /** 비회원 예약의 조회 토큰으로 주문을 준비한다. */
    @PostMapping("/api/reservations/{reservationNo}/card-payments")
    public ApiResponse<CardPaymentOrder> guest(@PathVariable String reservationNo,
            @RequestHeader(name = "X-Reservation-Token", required = false) String token) {
        return ApiResponse.ok(cards.prepare(reservationNo, token, null));
    }

    /** 회원 주문은 로그인한 회원의 예약에서만 준비한다. */
    @PostMapping("/api/me/reservations/{reservationNo}/card-payments")
    public ApiResponse<CardPaymentOrder> member(@PathVariable String reservationNo,
            @RequestAttribute(MemberSessionFilter.MEMBER_LOGIN) LoginMember member) {
        return ApiResponse.ok(cards.prepare(reservationNo, null, member));
    }
}
