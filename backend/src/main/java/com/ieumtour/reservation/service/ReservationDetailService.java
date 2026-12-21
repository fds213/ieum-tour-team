package com.ieumtour.reservation.service;

import static com.ieumtour.common.util.KoreaTime.toApi;
import static com.ieumtour.reservation.entity.ReservationStatus.CONFIRMED;
import static com.ieumtour.reservation.entity.ReservationStatus.REQUESTED;
import static com.ieumtour.reservation.service.ReservationErrorCode.RESERVATION_ACCESS_DENIED;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.MemberReservationItem;
import com.ieumtour.reservation.dto.ReservationDetail;
import com.ieumtour.reservation.dto.ReservationDetail.NextPayment;
import com.ieumtour.reservation.dto.ReservationDetail.PaymentSummary;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.reservation.repository.ReservationOptionRepository;
import java.util.ArrayList;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationDetailService {

    private final ReservationOptionRepository options;

    private final ReservationRepository reservationRepository;
    private final ReservationAccessStore accessStore;
    private final ReservationCardPolicy cards;

    /** 토큰을 확인한 뒤 입금 정정과 겹쳐도 결제상태와 입금 내역을 같은 시점으로 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReservationDetail getDetail(String reservationNo, String token) {
        if (token == null || token.isBlank()) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        Long id = reservationRepository.findIdByReservationNo(normalize(reservationNo));
        if (id == null || !accessStore.verify(token, id)) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        return detail(id);
    }

    /** 내 예약 건수와 해당 쪽을 같은 시점에 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<MemberReservationItem> getMemberReservations(long memberId, Pageable pageable) {
        return reservationRepository.findMemberReservations(memberId, pageable)
                .map(row -> new MemberReservationItem(row.reservationNo(), row.productName(), row.departureDate(),
                        toApi(row.requestedAt()), row.status(), row.paymentStatus(), row.totalAmount()));
    }

    /** 본인의 예약인지 먼저 확인하고, 다른 회원·비회원·없는 번호에는 같은 오류를 준다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ReservationDetail getMemberDetail(long memberId, String reservationNo) {
        Long id = reservationRepository.findMemberReservationId(memberId, normalize(reservationNo));
        if (id == null) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        return detail(id);
    }

    /** 두 상세 경로에 같은 예약번호 규칙을 적용한다. */
    private static String normalize(String reservationNo) {
        String number = reservationNo.strip();
        if (!number.matches("[A-Za-z0-9-]+")) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        return number.toUpperCase(Locale.ROOT);
    }

    /** 권한 확인이 끝난 예약만 읽고, 회원·비회원의 연락처를 똑같이 가린다. */
    private ReservationDetail detail(long id) {
        Reservation reservation = reservationRepository.findDetail(id);
        if (reservation == null) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        var product = reservation.getProduct();
        var departure = reservation.getDeparture();
        var departureDetail = new ReservationDetail.Departure(
                departure.getId(), product.getId(), product.getName(),
                reservationRepository.findThumbnailUrl(product.getId()), product.getNights(), product.getDays(),
                departure.getDepartureDate(), departure.getReturnDate(), departure.getStartTime(),
                departure.getDeparturePlace(), departure.getFlightInfo());
        boolean cancelable = reservation.getStatus() == REQUESTED || reservation.getStatus() == CONFIRMED;

        var payments = new ArrayList<PaymentSummary>();
        long paidAmount = 0;
        long regularAmount = 0;
        for (var row : reservationRepository.findCustomerPayments(id)) {
            payments.add(new PaymentSummary(row.type(), row.amount(), toApi(row.paidAt())));
            paidAmount = Math.addExact(paidAmount, row.amount());
            if (row.type() != Payment.Type.EXTRA) {
                regularAmount = Math.addExact(regularAmount, row.amount());
            }
        }

        NextPayment next = nextPayment(reservation, regularAmount);
        return new ReservationDetail(
                reservation.getReservationNo(), reservation.getStatus(), reservation.getPaymentStatus(),
                reservation.getPaymentPlan(), reservation.getPaymentMethod(),
                toApi(reservation.getRequestedAt()), toApi(reservation.getConfirmedAt()),
                toApi(reservation.getCancelRequestedAt()), reservation.getCancelReason(), cancelable, departureDetail,
                reservation.getPaxAdult(), reservation.getPaxChild(), reservation.getPaxInfant(),
                reservation.getTotalAmount(), reservation.getDepositAmount(), paidAmount,
                toApi(reservation.getDepositDueAt()), toApi(reservation.getBalanceDueAt()),
                next, cards.guide(reservation, next), payments, reservation.getBookerName(),
                maskPhone(reservation.getBookerPhone()), maskEmail(reservation.getBookerEmail()),
                reservation.getCustomerRequest(), reservationRepository.findDetailTravelers(id), options.findDetailOptions(id),
                product.getCancelPolicyHtml());
    }

    /** 첫 입금은 신청 때 정한 금액으로, 잔금은 추가요금을 제외한 입금액으로 안내한다. */
    static NextPayment nextPayment(Reservation reservation, long regularAmount) {
        if (reservation.getStatus() != REQUESTED && reservation.getStatus() != CONFIRMED) {
            return null;
        }
        if (reservation.getPaymentStatus() == PaymentStatus.DEPOSIT_PAID) {
            long balance = reservation.getTotalAmount() - regularAmount;
            if (regularAmount == 0 || balance <= 0) {
                return null;
            }
            var dueAt = reservation.getBalanceDueAt();
            return new NextPayment(Payment.Type.BALANCE, balance,
                    toApi(dueAt != null ? dueAt : reservation.getDepositDueAt()));
        }
        if (reservation.getPaymentStatus() != PaymentStatus.UNPAID) {
            return null;
        }
        boolean full = reservation.getPaymentPlan() == PaymentPlan.FULL;
        return new NextPayment(full ? Payment.Type.FULL : Payment.Type.DEPOSIT,
                full ? reservation.getTotalAmount() : reservation.getDepositAmount(),
                toApi(reservation.getDepositDueAt()));
    }

    /** 저장된 휴대폰번호의 가운데 숫자를 가린다. */
    private static String maskPhone(String phone) {
        int suffixStart = phone.length() - 4;
        return phone.substring(0, 3) + "-" + "*".repeat(suffixStart - 3) + "-" + phone.substring(suffixStart);
    }

    /** 이메일 아이디가 두 글자 이하면 한 글자, 그보다 길면 두 글자만 남긴다. */
    private static String maskEmail(String email) {
        int separator = email.lastIndexOf('@');
        if (separator <= 0 || separator == email.length() - 1) {
            return "***";
        }
        int visible = email.codePointCount(0, separator) <= 2 ? 1 : 2;
        return email.substring(0, email.offsetByCodePoints(0, visible)) + "***" + email.substring(separator);
    }
}
