package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.reservation.dto.AdminReservationListItem;
import com.ieumtour.reservation.dto.AdminReservationSearchCondition;
import com.ieumtour.reservation.dto.AdminReservationStatusRequest;
import com.ieumtour.reservation.dto.AdminReservationStatusResponse;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.repository.AdminReservationRepository;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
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
    private final ReservationService reservationService;
    private final PaymentRepository payments;
    private final ReservationCardPaymentGuard cardPayments;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /** 예약접수에서 확정할 때만 예약 하나를 잠그고 나머지는 출발건부터 잠근다. */
    @Transactional
    public AdminReservationStatusResponse changeStatus(long id, AdminReservationStatusRequest request, long adminId) {
        Reservation reservation = switch (request.status()) {
            case CONFIRMED -> request.fromStatus() == ReservationStatus.REQUESTED
                    ? confirm(id, request, adminId) : changeCompletion(id, request, adminId);
            case COMPLETED -> changeCompletion(id, request, adminId);
            case REJECTED, CANCELLED -> cancelOrReject(id, request, adminId);
            default -> throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        };
        return new AdminReservationStatusResponse(id, reservation.getStatus(), reservation.getPaymentStatus());
    }

    /** 출발건과 예약을 잠근 뒤 한 시각으로 기한을 검사하고 이력을 남긴다. 좌석과 최초 확정 시각은 유지한다. */
    private Reservation changeCompletion(long id, AdminReservationStatusRequest request, long adminId) {
        Reservation reservation = reservationService.lockForRefund(id);
        ReservationStatus current = reservation.getStatus();
        if (current != request.fromStatus()) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        }
        ReservationStatusPolicy.requireAllowed(current, request.status(), ReservationStatusHistory.Actor.ADMIN, null);
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        LocalDate today = LocalDate.ofInstant(now, KoreaTime.ZONE);
        if (request.status() == ReservationStatus.COMPLETED) {
            var departure = reservation.getDeparture();
            boolean paid = reservation.getPaymentStatus() == PaymentStatus.PAID
                    || (reservation.getTotalAmount() == 0 && reservation.getPaymentStatus() == PaymentStatus.UNPAID);
            if (!paid || departure.getStatus() == DepartureStatus.CANCELLED || departure.getReturnDate().isAfter(today)) {
                throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
            }
        } else {
            var last = reservations.lastCompletedAt(id);
            if (last == null || !today.equals(LocalDate.ofInstant(last, KoreaTime.ZONE))) {
                throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
            }
        }
        reservation.changeStatus(request.status(), adminId);
        reservations.saveHistory(new ReservationStatusHistory(
                reservation, current, request.status(), request.reason(), adminId, now));
        return reservation;
    }

    /** 상태와 카드 주문을 확인한 뒤, 추가요금까지 정정되지 않은 입금이 하나라도 있으면 환불로 안내한다. */
    private Reservation cancelOrReject(long id, AdminReservationStatusRequest request, long adminId) {
        Reservation reservation = reservationService.lockForRefund(id);
        ReservationStatusPolicy.requireDirectCancelOrReject(reservation.getStatus(), request.fromStatus(), request.status());
        if (!cardPayments.closeIfSafe(reservation)) {
            throw new BusinessException(ReservationErrorCode.CARD_PAYMENT_IN_PROGRESS);
        }
        if (payments.sumActive(id, true, Payment.Type.EXTRA).signum() > 0) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_REFUND_REQUIRED);
        }
        reservationService.changeForRefund(reservation, request.fromStatus(), request.status(), request.reason(), adminId);
        return reservation;
    }

    /** 입금 등록·정정과 같은 행을 잠근 뒤 화면에서 본 두 상태가 그대로일 때만 확정한다. */
    private Reservation confirm(long id, AdminReservationStatusRequest request, long adminId) {
        if (request.fromPaymentStatus() == null) {
            throw BusinessException.invalidField("fromPaymentStatus", "상세에서 확인한 결제상태가 필요합니다.");
        }
        Reservation reservation = reservationService.lockReservation(id);
        if (reservation.getStatus() != ReservationStatus.REQUESTED || request.fromStatus() != reservation.getStatus()
                || request.fromPaymentStatus() != reservation.getPaymentStatus()) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        }
        reservation.confirm(adminId, clock.instant());
        reservations.saveHistory(new ReservationStatusHistory(reservation, request.reason(), adminId));
        events.publishEvent(ReservationAlimtalkMessage.confirmed(reservation));
        return reservation;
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
