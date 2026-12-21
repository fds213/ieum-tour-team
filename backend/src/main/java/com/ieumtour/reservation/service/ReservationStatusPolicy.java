package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.ReservationStatus.CANCELLED;
import static com.ieumtour.reservation.entity.ReservationStatus.CANCEL_REQUESTED;
import static com.ieumtour.reservation.entity.ReservationStatus.COMPLETED;
import static com.ieumtour.reservation.entity.ReservationStatus.CONFIRMED;
import static com.ieumtour.reservation.entity.ReservationStatus.REJECTED;
import static com.ieumtour.reservation.entity.ReservationStatus.REQUESTED;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.entity.ReservationStatusHistory.Actor;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;

/** 예약 상태 전이와 미입금 자동 해제 조건을 검사한다. 좌석 변경은 호출하는 서비스가 맡는다. */
public final class ReservationStatusPolicy {

    private ReservationStatusPolicy() {}

    /** 한국 시각 월~금 18시부터 검사한다. 18시 정각 마감은 다음 평일에 처리한다. */
    static Optional<Instant> dueBefore(OffsetDateTime now) {
        return now.getDayOfWeek().getValue() > 5 || now.getHour() < 18
                ? Optional.empty() : Optional.of(now.toLocalDate().atTime(18, 0).toInstant(now.getOffset()));
    }

    /** 확보 좌석 수를 저장하기 전(#450)에는 유아가 있으면 잠금 뒤에도 신청 당시 좌석 수를 알 수 없다. */
    static boolean unpaidReleaseTarget(Reservation reservation, boolean hasPayment) {
        long firstAmount = reservation.getPaymentPlan() == PaymentPlan.FULL
                ? reservation.getTotalAmount() : reservation.getDepositAmount();
        return reservation.getStatus() == REQUESTED && reservation.getPaymentStatus() == PaymentStatus.UNPAID
                && reservation.getPaxInfant() == 0 && firstAmount > 0 && !hasPayment;
    }

    /** 자동 해제만 검사 시각과 출발일을 함께 따진다. */
    static boolean canReleaseUnpaid(Reservation reservation, OffsetDateTime now, boolean hasPayment) {
        return unpaidReleaseTarget(reservation, hasPayment)
                && dueBefore(now).filter(reservation.getDepositDueAt()::isBefore).isPresent()
                && !reservation.getDeparture().getDepartureDate().isBefore(now.toLocalDate());
    }

    /**
     * 직접 거절·취소(A-31·A-35)가 허용하는 전이만 통과시킨다: REQUESTED → REJECTED·CANCELLED, CONFIRMED → CANCELLED.
     * 화면이 본 상태({@code from})가 지금 상태와 다르면 같은 오류다. 취소요청 처리는 이 경로가 아니다.
     */
    public static void requireDirectCancelOrReject(
            ReservationStatus current, ReservationStatus from, ReservationStatus target) {
        boolean direct = current == from && (
                (current == REQUESTED && (target == REJECTED || target == CANCELLED))
                || (current == CONFIRMED && target == CANCELLED));
        if (!direct) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        }
        requireAllowed(current, target, Actor.ADMIN, null); // 전이표(user-flow.md 4.1)와 어긋나면 같은 오류
    }

    /** 취소요청 철회 시에는 이력에서 조회한 요청 직전 상태도 함께 받는다. */
    public static void requireAllowed(
            ReservationStatus current, ReservationStatus target, Actor actor, ReservationStatus beforeCancelRequest) {
        boolean allowed = current != null && target != null && actor != null && switch (actor) {
            case CUSTOMER -> (current == REQUESTED || current == CONFIRMED) && target == CANCEL_REQUESTED;
            case ADMIN -> switch (current) {
                case REQUESTED -> target == CONFIRMED || target == REJECTED || target == CANCELLED;
                case CONFIRMED -> target == CANCELLED || target == COMPLETED;
                case CANCEL_REQUESTED -> target == CANCELLED || (
                        target == beforeCancelRequest && (target == REQUESTED || target == CONFIRMED));
                case COMPLETED -> target == CONFIRMED;
                case CANCELLED, REJECTED -> false;
            };
            case SYSTEM -> false;
        };
        if (!allowed) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_INVALID_STATUS);
        }
    }
}
