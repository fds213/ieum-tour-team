package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.entity.CardCancellation;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.repository.CardCancellationRepository;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.RefundRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 행사취소(A-24)와 직접 취소·거절(A-35)의 환불과 카드 취소 건을 함께 만든다. 결제상태와 이력은 호출한 예약 서비스가 바꾼다. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
@RequiredArgsConstructor
public class ReservationRefundService {

    private final ReservationRepository reservations;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final CardCancellationRepository cancellations;

    /** 잠근 뒤 이번에 취소한 예약의 유효 입금 전액(추가요금 포함)을 수수료 없이 환불 대기로 남긴다. */
    public Optional<Long> createDepartureRefund(long reservationId, ReasonType reasonType, long adminId) {
        requireDepartureReason(reasonType);
        long paidTotal = payments.sumActive(reservationId, true, Payment.Type.EXTRA).longValueExact();
        if (paidTotal == 0) {
            return Optional.empty();
        }
        Refund refund = save(new Refund(reservationId, reasonType, paidTotal, 0, adminId),
                reservations.findForUpdate(reservationId).getPaymentMethod());
        return Optional.of(refund.getId());
    }

    /** 예약을 잠근 호출자가 양수 환불을 넘긴다. 배분이나 저장이 실패하면 취소와 좌석 반환도 되돌린다. */
    Refund save(Refund refund, PaymentMethod method) {
        Refund saved = refunds.save(refund);
        if (method == PaymentMethod.CARD) {
            for (Allocation part : allocate(saved.getReservationId(), saved.getRefundAmount())) {
                cancellations.save(new CardCancellation(saved, part.paymentId(), part.amount()));
            }
        }
        return saved;
    }

    record Allocation(long paymentId, long amount) {}

    /** 최근 승인부터 채우면 마지막 입금 한 건만 부분취소가 될 수 있다. */
    List<Allocation> allocate(long reservationId, long refundAmount) {
        List<Allocation> parts = new ArrayList<>();
        long remaining = refundAmount;
        for (var payment : payments.findRefundableCards(reservationId)) {
            if (remaining == 0) {
                break;
            }
            long amount = Math.min(payment.amount(), remaining);
            parts.add(new Allocation(payment.paymentId(), amount));
            remaining -= amount;
        }
        if (remaining != 0) {
            throw new IllegalStateException("카드 입금에 환불액을 모두 배정할 수 없습니다.");
        }
        return parts;
    }

    /** 예약이 없는 출발건에서도 행사취소 사유 두 가지만 허용한다. */
    static void requireDepartureReason(ReasonType reasonType) {
        if (reasonType != ReasonType.MIN_PAX_NOT_MET && reasonType != ReasonType.AGENCY) {
            throw BusinessException.invalidField("reasonType", "행사취소 사유는 인원 미달 또는 여행사 사정이어야 합니다.");
        }
    }
}
