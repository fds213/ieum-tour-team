package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.ReservationCreated;
import com.ieumtour.reservation.dto.ReservationLookupRequest;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.reservation.service.ReservationAccessStore.IssuedToken;
import com.ieumtour.reservation.service.ReservationAccessStore.LookupResult;
import com.ieumtour.reservation.service.ReservationAccessStore.LookupStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReservationLookupService {

    private final ReservationRepository reservationRepository;
    private final ReservationAccessStore accessStore;

    /** 예약번호와 예약자 휴대폰이 맞으면 조회 토큰을 발급한다. 없는 번호와 틀린 휴대폰은 같은 오류다. */
    public ReservationCreated lookup(ReservationLookupRequest request) {
        LookupResult result = accessStore.lookup(request.reservationNo(),
                () -> reservationRepository.findIdByBooker(request.reservationNo(), request.bookerPhone()));
        if (result.status() == LookupStatus.LIMITED) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_LOOKUP_LIMITED);
        }
        if (result.status() == LookupStatus.FAILED) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_LOOKUP_FAILED);
        }
        IssuedToken token = accessStore.issue(result.reservationId());
        return new ReservationCreated(request.reservationNo(), token.token(), KoreaTime.toApi(token.expiresAt()));
    }
}
