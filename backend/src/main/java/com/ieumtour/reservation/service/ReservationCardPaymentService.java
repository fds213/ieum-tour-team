package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_CONFLICT;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_EXPIRED;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_IN_PROGRESS;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_NOT_FOUND;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_NOT_PAYABLE;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_UNAVAILABLE;
import static com.ieumtour.reservation.service.ReservationErrorCode.RESERVATION_ACCESS_DENIED;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.member.service.MemberService;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.member.service.MemberSessions;
import com.ieumtour.reservation.dto.CardPaymentConfirmRequest;
import com.ieumtour.reservation.dto.CardPaymentOrder;
import com.ieumtour.reservation.dto.CardPaymentResult;
import com.ieumtour.reservation.dto.ReservationDetail.CardPayment.State;
import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationCardPaymentService {
    private final ReservationRepository reservations;
    private final ReservationAccessStore tokens;
    private final MemberService members;
    private final MemberSessions sessions;
    private final PaymentRepository payments;
    private final CardPaymentAttemptRepository attempts;
    private final ReservationCardPolicy policy;
    private final ReservationPaymentMethods methods;
    private final Clock clock;

    /** 예약과 주문을 차례로 잠그고 저장된 청구 내용으로 준비한다. 결제창을 열 때는 잠금이 끝난다. */
    @Transactional(noRollbackFor = NotPayable.class)
    public CardPaymentOrder prepare(String reservationNo, String token, LoginMember member) {
        Reservation reservation = lockOwned(reservationNo, token, member);
        if (reservation.getPaymentMethod() != PaymentMethod.CARD) {
            throw new BusinessException(CARD_PAYMENT_NOT_PAYABLE);
        }
        long id = reservation.getId();
        var open = attempts.lockOpen(id);
        long regular = payments.sumActive(id, false, Payment.Type.EXTRA).longValueExact();
        var next = ReservationDetailService.nextPayment(reservation, regular);
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        var decision = policy.evaluate(reservation, next, open, now);
        Instant tenMinutes = now.plusSeconds(600);
        Instant expires = switch (decision.state()) {
            case CONFIRMING, CHECK_REQUIRED -> throw new BusinessException(CARD_PAYMENT_IN_PROGRESS);
            case UNAVAILABLE -> throw new BusinessException(CARD_PAYMENT_UNAVAILABLE);
            case NONE, CLOSED -> {
                if (open != null) {
                    open.expire();
                }
                throw new NotPayable();
            }
            case PAYABLE -> decision.firstDeadline() == null || tenMinutes.isBefore(decision.firstDeadline())
                    ? tenMinutes : decision.firstDeadline();
        };
        Instant due = next.dueAt().toInstant();
        if (open != null) {
            if (open.reusable(next.paymentType(), next.amount(), due, now, expires)) {
                return order(open);
            }
            open.expire();
            // 미완료 주문은 예약당 하나다. IDENTITY 삽입보다 먼저 만료를 반영한다.
            attempts.flush();
        }
        return order(attempts.save(new CardPaymentAttempt(id, next.paymentType(), next.amount(), due, expires)));
    }

    record Start(CardPaymentAttempt order, CardPaymentResult previous) {}

    /** 예약과 해당 예약의 주문을 차례로 잠근다. 재전송은 기한이나 현재 청구 내용보다 먼저 판별한다. */
    @Transactional(noRollbackFor = NotPayable.class)
    Start start(String number, String token, LoginMember member, String orderId, CardPaymentConfirmRequest request) {
        var reservation = lockOwned(number, token, member);
        long id = reservation.getId();
        var order = attempts.lockOrder(id, orderId);
        if (order == null) {
            throw new BusinessException(CARD_PAYMENT_NOT_FOUND);
        }
        if (order.getPaymentKey() != null) {
            if (!order.getPaymentKey().equals(request.paymentKey()) || order.getAmount() != request.amount()) {
                throw new BusinessException(CARD_PAYMENT_CONFLICT);
            }
            return new Start(null, CardPaymentResult.from(order, reservation.getPaymentStatus()));
        }
        // 예약 → 주문 → 키 순서다. 기다린 뒤의 시각으로 기한을 보고, 원문 중복은 별도 조회로 판단한다.
        attempts.lockPaymentKey(request.paymentKey().hashCode());
        requireCurrent(id, token, member);
        Instant now = clock.instant();
        Instant second = now.truncatedTo(ChronoUnit.SECONDS);
        if (order.getStatus() != CardPaymentAttempt.Status.READY || second.isAfter(order.getExpiresAt())) {
            throw new BusinessException(CARD_PAYMENT_EXPIRED);
        }
        long regular = payments.sumActive(id, false, Payment.Type.EXTRA).longValueExact();
        var next = ReservationDetailService.nextPayment(reservation, regular);
        var state = policy.evaluate(reservation, next, order, second).state();
        if (reservation.getPaymentMethod() != PaymentMethod.CARD || state == State.NONE || state == State.CLOSED
                || !order.reusable(next.paymentType(), next.amount(), next.dueAt().toInstant(), second, order.getExpiresAt())) {
            order.expire();
            throw new NotPayable();
        }
        if (request.amount() != order.getAmount() || attempts.existsByPaymentKey(request.paymentKey())) {
            throw new BusinessException(CARD_PAYMENT_CONFLICT);
        }
        if (state == State.UNAVAILABLE) {
            throw new BusinessException(CARD_PAYMENT_UNAVAILABLE);
        }
        order.startConfirmation(request.paymentKey(), now);
        return new Start(order, null);
    }

    /** 승인 반영과 겹쳐도 주문과 예약의 결제상태를 같은 시점으로 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CardPaymentResult result(String number, String token, LoginMember member, String orderId) {
        long id = ownedId(number, token, member);
        var order = attempts.findByReservationIdAndOrderId(id, orderId);
        if (order == null) {
            throw new BusinessException(CARD_PAYMENT_NOT_FOUND);
        }
        return CardPaymentResult.from(order, reservations.findDetail(id).getPaymentStatus());
    }

    /** 비회원 토큰과 로그인한 회원의 예약을 구분한다. 필터를 지난 뒤 끝난 로그인이면 예약을 찾기 전에 거절한다. */
    private long ownedId(String reservationNo, String token, LoginMember member) {
        if (member != null && !sessions.current(member)) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
        String number = ReservationDetailService.normalize(reservationNo);
        Long id = member == null ? reservations.findGuestReservationId(number)
                : reservations.findMemberReservationId(member.id(), number);
        if (id == null || (member == null && !tokens.verify(token, id))) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        return id;
    }

    /** 권한이 없는 예약을 잠그지 않고, 잠금 뒤 토큰이나 회원 세션이 여전히 유효한지 다시 본다. */
    private Reservation lockOwned(String reservationNo, String token, LoginMember member) {
        long id = ownedId(reservationNo, token, member);
        var reservation = reservations.findForUpdate(id);
        if (reservation == null || !Objects.equals(reservation.getMemberId(), member == null ? null : member.id())) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        requireCurrent(id, token, member);
        return reservation;
    }

    /** 잠금 대기가 끝날 때마다 비회원 토큰이나 현재 회원 인증을 다시 확인한다. */
    private void requireCurrent(long id, String token, LoginMember member) {
        if (member == null && !tokens.verify(token, id)) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        if (member != null && (!member.validAt(clock.instant())
                || members.active(member).isEmpty() || !sessions.current(member))) {
            throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
        }
    }

    /** 업체에 전달할 이름에는 결제 종류만 넣는다. */
    private CardPaymentOrder order(CardPaymentAttempt attempt) {
        String name = switch (attempt.getPaymentType()) {
            case FULL -> "전액";
            case DEPOSIT -> "예약금";
            case BALANCE -> "잔금";
            case EXTRA -> throw new IllegalStateException("추가요금은 카드로 받을 수 없습니다.");
        };
        return new CardPaymentOrder(attempt.getOrderId(), "이음여행 시험 결제(" + name + ")",
                attempt.getPaymentType(), attempt.getAmount(), KoreaTime.toApi(attempt.getExpiresAt()), methods.clientKey());
    }

    /** 준비 주문을 닫은 경우에만 그 변경을 되돌리지 않고 거절한다. */
    private static class NotPayable extends BusinessException {
        NotPayable() {
            super(CARD_PAYMENT_NOT_PAYABLE);
        }
    }
}
