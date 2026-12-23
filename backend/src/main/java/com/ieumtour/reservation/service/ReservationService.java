package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.entity.Departure;
import com.ieumtour.product.service.DepartureSeatService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.reservation.dto.ReservationDepartureCancelResult;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationChannel;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory;
import com.ieumtour.reservation.entity.ReservationTraveler;
import com.ieumtour.reservation.repository.AdminReservationDetailRepository;
import com.ieumtour.reservation.repository.RefundRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class ReservationService {

    private final ReservationRepository repository;
    private final RefundRepository refunds;
    private final AdminReservationDetailRepository details;
    private final DepartureSeatService departureSeatService;
    private final ReservationRefundService departureRefunds;
    private final ReservationCardPaymentGuard cardPayments;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    /** 좌석 확보와 가격 계산 뒤 예약·여행자를 저장하고 약관 동의에 쓸 예약 키를 돌려준다. */
    public long saveReservation(ReservationSaveCommand command) {
        return saveReservation(command, Instant.now(clock), null, PaymentMethod.BANK_TRANSFER);
    }

    /** 접수 시각과 로그인한 회원 번호(비회원이면 null)를 예약에 함께 저장하고 약관 동의에 쓸 예약 키를 돌려준다. */
    public long saveReservation(ReservationSaveCommand command, Instant requestedAt, Long memberId,
                                PaymentMethod paymentMethod) {
        if (requestedAt == null) {
            throw new IllegalArgumentException("예약 접수 시각이 필요합니다.");
        }
        if (command.travelers().isEmpty()) {
            throw new IllegalArgumentException("예약에는 여행자가 한 명 이상 필요합니다.");
        }
        Departure departure = repository.findDeparture(command.departureId());
        if (departure == null) {
            throw new IllegalArgumentException("저장할 예약의 출발건이 없습니다.");
        }
        Reservation reservation = new Reservation(command, departure, requestedAt, memberId, paymentMethod);
        repository.save(reservation, command.travelers().stream()
                .map(traveler -> new ReservationTraveler(reservation, traveler)).toList());
        return reservation.getId();
    }

    /** 약관 동의 기록 뒤 같은 트랜잭션에서 첫 예약 상태 이력을 한 번만 저장한다. */
    public void saveInitialStatusHistory(long reservationId) {
        Reservation reservation = repository.findForUpdate(reservationId);
        if (reservation == null || reservation.getChannel() != ReservationChannel.WEB
                || reservation.getStatus() != ReservationStatus.REQUESTED) {
            throw new IllegalStateException("첫 상태 이력을 남길 예약접수 건이 없습니다.");
        }
        if (repository.hasStatusHistory(reservationId)) {
            throw new IllegalStateException("예약 상태 이력이 이미 있습니다.");
        }
        repository.saveHistory(new ReservationStatusHistory(reservation));
    }

    /**
     * 출발건 → 예약 순서로 잠그고 최신 예약을 돌려준다(행사취소 A-24와 같은 순서, #253). 출발건 번호만 잠금 없이 먼저 읽는다.
     * 없는 예약은 RESERVATION_NOT_FOUND, 없는 출발건은 DEPARTURE_NOT_FOUND.
     */
    public Reservation lockForRefund(long reservationId) {
        Long departureId = repository.findDepartureId(reservationId);
        if (departureId == null) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND);
        }
        departureSeatService.lockDeparture(departureId);
        return lockReservation(reservationId);
    }

    /** 예약 행만 잠그고 최신 값을 돌려준다. 좌석을 바꾸지 않는 환불 완료처럼 출발건이 필요 없을 때 쓴다. */
    public Reservation lockReservation(long reservationId) {
        Reservation reservation = repository.findForUpdate(reservationId);
        if (reservation == null) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND);
        }
        return reservation;
    }

    /**
     * 직접 거절·취소로 예약상태를 바꾸고 이력을 남기며 좌석을 한 번 푼다. 허용 전이와 화면이 본 상태(fromStatus) 확인은
     * 이 메서드가 가장 먼저 한다 — 어긋나면 상태·이력·좌석을 바꾸기 전에 RESERVATION_INVALID_STATUS 로 멈춘다.
     * A-31 이 쓸 때는 출발건 → 예약 순서로 잠근 예약과 요청의 fromStatus 를 그대로 넘긴다.
     */
    public void changeForRefund(
            Reservation reservation, ReservationStatus fromStatus, ReservationStatus target, String reason, long adminId) {
        ReservationStatusPolicy.requireDirectCancelOrReject(reservation.getStatus(), fromStatus, target);
        changeStatusWithHistory(reservation, target, reason, adminId);
        releaseSeats(reservation);
    }

    /** 직접 취소·거절과 미입금 자동 해제는 예약에 저장된 확보 좌석 수(미기록 건은 현재 설정 계산값)를 돌려준다. */
    void releaseSeats(Reservation reservation) {
        departureSeatService.releaseSeats(reservation.getDeparture().getId(), seatsToRelease(reservation));
    }

    /** 예약에 저장된 확보 좌석 수를 돌려준다. 저장값 0도 그대로 쓰고, 미기록(null) 건만 현재 유아 좌석 설정으로 계산한다. */
    int seatsToRelease(Reservation reservation) {
        Integer saved = reservation.getOccupiedSeats();
        if (saved != null) {
            return saved;
        }
        return occupiedSeats(reservation.getPaxAdult(), reservation.getPaxChild(), reservation.getPaxInfant());
    }

    /**
     * 상품 서비스가 출발건을 잠그고 CANCELLED로 바꾼 트랜잭션에서 호출한다(A-24).
     * 여행완료나 카드 결제 확인 중인 예약이 있거나 저장에 실패하면 예외를 그대로 올려 출발건 변경까지 되돌린다.
     */
    public ReservationDepartureCancelResult cancelForDeparture(long departureId, ReasonType reasonType, long adminId) {
        ReservationRefundService.requireDepartureReason(reasonType);
        String reason = reasonType == ReasonType.MIN_PAX_NOT_MET ? "행사취소(인원 미달)" : "행사취소(여행사 사정)";
        List<Reservation> reservations = repository.findByDepartureForUpdate(departureId);
        if (reservations.stream().anyMatch(r -> r.getStatus() == ReservationStatus.COMPLETED)) {
            throw new BusinessException(ProductErrorCode.DEPARTURE_INVALID_STATUS,
                    "여행완료 예약이 있어 행사취소할 수 없습니다. 출발건 상세에서 예약 목록을 확인해 주세요.");
        }

        var targets = reservations.stream()
                .filter(r -> r.getStatus() != ReservationStatus.CANCELLED && r.getStatus() != ReservationStatus.REJECTED)
                .toList();
        for (Reservation reservation : targets) {
            if (!cardPayments.closeIfSafe(reservation)) {
                throw new BusinessException(ProductErrorCode.DEPARTURE_INVALID_STATUS,
                        "카드 결제를 확인하고 있는 예약이 있어 행사취소할 수 없습니다. 예약 상세에서 결제를 확인해 주세요.");
            }
        }

        int cancelled = 0;
        int pending = 0;
        int seats = 0;
        for (Reservation reservation : targets) {
            ReservationStatusPolicy.requireAllowed(reservation.getStatus(), ReservationStatus.CANCELLED,
                    ReservationStatusHistory.Actor.ADMIN, null);
            changeStatusWithHistory(reservation, ReservationStatus.CANCELLED, reason, adminId);
            cancelled++;
            seats = Math.addExact(seats, seatsToRelease(reservation));
            if (departureRefunds.createDepartureRefund(reservation.getId(), reasonType, adminId).isPresent()) {
                changePaymentStatusWithHistory(reservation, PaymentStatus.REFUND_PENDING, adminId, reason);
                pending++;
            }
        }
        if (cancelled > 0) {
            departureSeatService.releaseSeats(departureId, seats);
        }
        return new ReservationDepartureCancelResult(cancelled, pending);
    }

    /** 호출자가 전이를 확인한 예약의 상태를 바꾸고 관리자와 사유를 이력에 남긴다. */
    private void changeStatusWithHistory(Reservation reservation, ReservationStatus target, String reason, long adminId) {
        ReservationStatus previous = reservation.getStatus();
        reservation.changeStatus(target, adminId);
        repository.saveHistory(new ReservationStatusHistory(
                reservation, previous, target, reason, adminId, Instant.now(clock)));
        if (target == ReservationStatus.CANCELLED) {
            events.publishEvent(ReservationAlimtalkMessage.cancelled(reservation));
        }
    }

    /**
     * 좌석을 잡는 인원은 성인+아동(+유아: 사이트 설정 infant_occupies_seat, ERD 5.2). 신청(C-10)에서 확보 좌석 수를 구할 때와
     * 확보 좌석 수가 미기록(null)인 기존 예약의 좌석을 반환할 때 쓴다.
     */
    public int occupiedSeats(int adult, int child, int infant) {
        return adult + child + (details.infantOccupiesSeat() ? infant : 0);
    }

    /**
     * 환불 기록으로 결제상태를 다시 계산한다. 양수인 대기 환불이 있으면 환불대기, 없고 완료가 있으면 환불완료,
     * 환불 기록이 없으면(전액 수수료) 그대로 둔다. 값이 바뀔 때만 이력을 남기고 바뀐 뒤의 결제상태를 돌려준다.
     */
    public PaymentStatus refreshPaymentStatus(long reservationId, long adminId, String reason) {
        Reservation reservation = lockReservation(reservationId);
        PaymentStatus next = reservation.getPaymentStatus();
        if (refunds.countByReservationIdAndStatus(reservationId, RefundStatus.PENDING) > 0) {
            next = PaymentStatus.REFUND_PENDING;
        } else if (refunds.countByReservationIdAndStatus(reservationId, RefundStatus.DONE) > 0) {
            next = PaymentStatus.REFUNDED;
        }
        changePaymentStatusWithHistory(reservation, next, adminId, reason);
        return next;
    }

    /** 잠긴 예약의 결제상태가 바뀔 때만 관리자 이력을 한 건 남긴다. */
    private void changePaymentStatusWithHistory(Reservation reservation, PaymentStatus next, long adminId, String reason) {
        PaymentStatus previous = reservation.getPaymentStatus();
        if (next != previous) {
            reservation.updatePaymentStatus(next, adminId);
            repository.saveHistory(new ReservationStatusHistory(
                    reservation, previous, next, reason, adminId, Instant.now(clock)));
        }
    }
}
