package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSessionFilter;
import com.ieumtour.reservation.dto.CardPaymentConfirmRequest;
import com.ieumtour.reservation.dto.CardPaymentOrder;
import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.service.ReservationCardPaymentConfirmService;
import com.ieumtour.reservation.service.ReservationCardPaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ReservationCardPaymentController {
    private final ReservationCardPaymentService cards;
    private final ReservationCardPaymentConfirmService confirmations;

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

    /** 비회원 예약의 조회 토큰으로 승인한다. */
    @PostMapping("/api/reservations/{reservationNo}/card-payments/{orderId}/confirm")
    public ApiResponse<CardPaymentResult> confirmGuest(@PathVariable String reservationNo, @PathVariable String orderId,
            @RequestHeader(name = "X-Reservation-Token", required = false) String token,
            @RequestBody CardPaymentConfirmRequest request) {
        return ApiResponse.ok(confirmations.confirm(reservationNo, token, null, orderId, request));
    }

    /** 회원 본인의 예약에서 승인한다. */
    @PostMapping("/api/me/reservations/{reservationNo}/card-payments/{orderId}/confirm")
    public ApiResponse<CardPaymentResult> confirmMember(@PathVariable String reservationNo, @PathVariable String orderId,
            @RequestAttribute(MemberSessionFilter.MEMBER_LOGIN) LoginMember member,
            @RequestBody CardPaymentConfirmRequest request) {
        return ApiResponse.ok(confirmations.confirm(reservationNo, null, member, orderId, request));
    }

    /** 비회원 예약의 주문 결과를 읽는다. */
    @GetMapping("/api/reservations/{reservationNo}/card-payments/{orderId}")
    public ApiResponse<CardPaymentResult> guestResult(@PathVariable String reservationNo, @PathVariable String orderId,
            @RequestHeader(name = "X-Reservation-Token", required = false) String token) {
        return ApiResponse.ok(cards.result(reservationNo, token, null, orderId));
    }

    /** 회원 본인의 주문 결과를 읽는다. */
    @GetMapping("/api/me/reservations/{reservationNo}/card-payments/{orderId}")
    public ApiResponse<CardPaymentResult> memberResult(@PathVariable String reservationNo, @PathVariable String orderId,
            @AuthenticationPrincipal LoginMember member) {
        return ApiResponse.ok(cards.result(reservationNo, null, member, orderId));
    }
}
