package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.dto.AdminReservationDetailResponse;
import com.ieumtour.reservation.dto.AdminReservationDetailResponse.Departure;
import com.ieumtour.reservation.dto.AdminReservationDetailResponse.History;
import com.ieumtour.reservation.dto.AdminReservationDetailResponse.PaymentItem;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.Reservation;
import com.ieumtour.reservation.repository.AdminReservationDetailRepository;
import com.ieumtour.reservation.repository.ReservationOptionRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminReservationDetailService {

    private final ReservationOptionRepository options;

    private final ReservationRepository reservations;
    private final AdminReservationDetailRepository details;

    /** 입금 정정과 겹쳐도 예약 상태, 입금, 이력을 같은 DB 시점에서 읽는다. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public AdminReservationDetailResponse getDetail(long id) {
        Reservation reservation = reservations.findDetail(id);
        if (reservation == null) {
            throw new BusinessException(ReservationErrorCode.RESERVATION_NOT_FOUND);
        }
        var departure = reservation.getDeparture();
        var product = reservation.getProduct();
        var departureDetail = new Departure(departure.getId(), product.getId(), product.getName(),
                departure.getDepartureDate(), departure.getReturnDate(), departure.getStatus(),
                departure.getMaxPax(), departure.getReservedPax());

        var paymentRows = details.findPayments(id);
        long paidAmount = 0;
        long regularAmount = 0;
        for (var row : paymentRows) {
            if (row.voidedAt() == null) {
                paidAmount = Math.addExact(paidAmount, row.amount());
                if (row.type() != Payment.Type.EXTRA) {
                    regularAmount = Math.addExact(regularAmount, row.amount());
                }
            }
        }
        var payments = paymentRows.stream().map(row -> new PaymentItem(row.id(), row.type(), row.amount(),
                row.depositorName(), KoreaTime.toApi(row.paidAt()), KoreaTime.toApi(row.voidedAt()),
                row.voidReason())).toList();
        var history = details.findHistory(id).stream().map(row -> new History(row.field(), row.fromValue(),
                row.toValue(), row.changedByType(), row.changedById(), row.changedByName(), row.reason(),
                KoreaTime.toApi(row.createdAt()))).toList();

        return new AdminReservationDetailResponse(id, reservation.getReservationNo(), reservation.getChannel(),
                KoreaTime.toApi(reservation.getRequestedAt()), KoreaTime.toApi(reservation.getConfirmedAt()),
                reservation.getStatus(), reservation.getPaymentStatus(), reservation.getPaymentPlan(),
                reservation.getPaymentMethod(), departureDetail,
                details.infantOccupiesSeat(), reservation.getPaxAdult(), reservation.getPaxChild(),
                reservation.getPaxInfant(), details.findTravelers(id), reservation.getBookerName(),
                reservation.getBookerPhone(), reservation.getBookerEmail(), reservation.getCustomerRequest(),
                reservation.getCashReceiptRequested(), reservation.getTotalAmount(), reservation.getDepositAmount(),
                KoreaTime.toApi(reservation.getDepositDueAt()), KoreaTime.toApi(reservation.getBalanceDueAt()),
                options.findDetailOptions(id), paidAmount, Math.max(reservation.getTotalAmount() - regularAmount, 0), payments,
                history, List.of(), product.getCancelPolicyHtml());
    }
}
