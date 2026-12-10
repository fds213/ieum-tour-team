package com.ieumtour.reservation.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.ReservationAccess;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.dto.ReservationCreated;
import com.ieumtour.reservation.dto.ReservationLookupRequest;
import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.reservation.service.ReservationAccessStore.IssuedToken;
import com.ieumtour.reservation.service.ReservationApplyService;
import com.ieumtour.reservation.service.ReservationApplyService.Applied;
import com.ieumtour.reservation.service.ReservationLookupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 고객 예약 API. 명세: docs/api/reservation.md (C-10·C-12) */
@RestController
@RequiredArgsConstructor
public class ReservationController {

    private final ReservationApplyService applyService;
    private final ReservationAccessStore accessStore;
    private final ReservationLookupService lookupService;

    /** 예약 신청(C-10). 신청 트랜잭션이 커밋된 뒤 조회 토큰을 발급한다 — 토큰은 메모리에 있어 DB 롤백으로 되돌아가지 않는다 */
    @PostMapping("/api/reservations")
    public ApiResponse<ReservationCreated> apply(@Valid @RequestBody ReservationCreateRequest request) {
        Applied applied = applyService.apply(request);
        IssuedToken token = accessStore.issue(applied.reservationId());
        return ApiResponse.ok(new ReservationCreated(
                applied.reservationNo(), token.token(), KoreaTime.toApi(token.expiresAt())));
    }

    /** 비회원 예약 조회 확인(C-12). */
    @PostMapping("/api/reservations/lookup")
    public ApiResponse<ReservationAccess> lookup(@Valid @RequestBody ReservationLookupRequest request) {
        return ApiResponse.ok(lookupService.lookup(request));
    }
}
