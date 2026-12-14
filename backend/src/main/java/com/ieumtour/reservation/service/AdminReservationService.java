package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.AdminReservationListItem;
import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.dto.AdminReservationStatusRequest;
import com.ieumtour.reservation.dto.AdminReservationStatusResponse;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.repository.AdminReservationRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminReservationService {

    private final AdminReservationRepository repository;
    private final ReservationRepository reservations;
    private final Clock clock;

    /** 입금 등록·정정과 같은 행을 잠근 뒤 화면에서 본 두 상태가 그대로일 때만 확정한다. */
    @Transactional
    public AdminReservationStatusResponse confirm(long id, AdminReservationStatusRequest request, long adminId) {
        if (request.status() != ReservationStatus.CONFIRMED) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        }
        if (request.fromPaymentStatus() == null) {
            throw BusinessException.invalidField("fromPaymentStatus", "상세에서 확인한 결제상태가 필요합니다.");
        }
        Reservation reservation = reservations.findForUpdate(id);
        if (reservation == null) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND);
        }
        if (reservation.getStatus() != ReservationStatus.REQUESTED || request.fromStatus() != reservation.getStatus()
                || request.fromPaymentStatus() != reservation.getPaymentStatus()) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        }
        reservation.confirm(adminId, clock.instant());
        reservations.saveHistory(new ReservationStatusHistory(reservation, request.reason(), adminId));
        return new AdminReservationStatusResponse(id, reservation.getStatus(), reservation.getPaymentStatus());
    }

    /** 목록에서 필요한 값과 가린 연락처를 담아 돌려준다. */
    public Page<AdminReservationListItem> getReservations(AdminReservationSearchCondition condition, Pageable pageable) {
        return repository.findList(condition, pageable).map(row -> new AdminReservationListItem(
                row.id(), row.reservationNo(), KoreaTime.toApi(row.requestedAt()), row.productName(), row.departureDate(),
                row.bookerName(), maskPhone(row.bookerPhone()), row.paxAdult(), row.paxChild(), row.paxInfant(),
                row.totalAmount(), row.status(), row.paymentStatus(), row.channel()));
    }

    /** DB에 저장된 10~11자리 휴대폰 번호에서 앞 3자리와 뒤 4자리만 보인다. */
    private static String maskPhone(String phone) {
        return phone.substring(0, 3) + "-****-" + phone.substring(phone.length() - 4);
    }
}
