package com.ieumtour.reservation.service;

import static com.ieumtour.common.util.KoreaTime.toApi;
import static com.ieumtour.reservation.entity.ReservationStatus.CONFIRMED;
import static com.ieumtour.reservation.entity.ReservationStatus.REQUESTED;
import static com.ieumtour.reservation.service.ReservationErrorCode.RESERVATION_ACCESS_DENIED;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.ReservationDetail;
import com.ieumtour.reservation.dto.ReservationDetail.NextPayment;
import com.ieumtour.reservation.dto.ReservationDetail.PaymentType;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.util.List;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReservationDetailService {

    private final ReservationRepository reservationRepository;
    private final ReservationAccessStore accessStore;

    /** 토큰이 가리키는 예약과 요청한 예약이 일치한 뒤에만 상세 정보를 읽는다. */
    public ReservationDetail getDetail(String reservationNo, String token) {
        String number = reservationNo.strip();
        if (token == null || token.isBlank() || !number.matches("[A-Za-z0-9-]+")) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }
        Long id = reservationRepository.findIdByReservationNo(number.toUpperCase(Locale.ROOT));
        if (id == null || !accessStore.verify(token, id)) {
            throw new BusinessException(RESERVATION_ACCESS_DENIED);
        }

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

        // shortcut: 입금·옵션 저장 표가 생기면 합계와 저장 내역을 조회한다.
        return new ReservationDetail(
                reservation.getReservationNo(), reservation.getStatus(), reservation.getPaymentStatus(),
                reservation.getPaymentPlan(), toApi(reservation.getRequestedAt()), toApi(reservation.getConfirmedAt()),
                toApi(reservation.getCancelRequestedAt()), reservation.getCancelReason(), cancelable, departureDetail,
                reservation.getPaxAdult(), reservation.getPaxChild(), reservation.getPaxInfant(),
                reservation.getTotalAmount(), reservation.getDepositAmount(), 0,
                toApi(reservation.getDepositDueAt()), toApi(reservation.getBalanceDueAt()),
                nextPayment(reservation, cancelable), List.of(), reservation.getBookerName(),
                maskPhone(reservation.getBookerPhone()), maskEmail(reservation.getBookerEmail()),
                reservation.getCustomerRequest(), reservationRepository.findDetailTravelers(id), List.of(),
                product.getCancelPolicyHtml());
    }

    /** 첫 입금 금액과 기한을 신청 시 저장값으로 안내한다. */
    private static NextPayment nextPayment(Reservation reservation, boolean active) {
        // shortcut: 입금 내역이 생기면 DEPOSIT_PAID의 잔금을 실제 입금액으로 계산한다.
        if (!active || reservation.getPaymentStatus() != PaymentStatus.UNPAID) {
            return null;
        }
        boolean full = reservation.getPaymentPlan() == PaymentPlan.FULL;
        return new NextPayment(full ? PaymentType.FULL : PaymentType.DEPOSIT,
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
