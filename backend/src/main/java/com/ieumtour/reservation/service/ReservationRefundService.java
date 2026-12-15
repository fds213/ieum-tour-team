package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.repository.PaymentRepository;
import com.ieumtour.reservation.repository.RefundRepository;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 행사취소(A-24)에서 환불 기록만 만든다. 결제상태와 이력은 호출한 예약 서비스가 바꾼다. */
@Service
@RequiredArgsConstructor
public class ReservationRefundService {

    private final PaymentRepository payments;
    private final RefundRepository refunds;

    /** 잠근 뒤 이번에 취소한 예약의 유효 입금 전액(추가요금 포함)을 수수료 없이 환불 대기로 남긴다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<Long> createDepartureRefund(long reservationId, ReasonType reasonType, long adminId) {
        requireDepartureReason(reasonType);
        long paidTotal = payments.sumActive(reservationId, true, Payment.Type.EXTRA).longValueExact();
        if (paidTotal == 0) {
            return Optional.empty();
        }
        Refund refund = refunds.save(new Refund(reservationId, reasonType, paidTotal, 0, adminId));
        return Optional.of(refund.getId());
    }

    /** 예약이 없는 출발건에서도 행사취소 사유 두 가지만 허용한다. */
    static void requireDepartureReason(ReasonType reasonType) {
        if (reasonType != ReasonType.MIN_PAX_NOT_MET && reasonType != ReasonType.AGENCY) {
            throw BusinessException.invalidField("reasonType", "행사취소 사유는 인원 미달 또는 여행사 사정이어야 합니다.");
        }
    }
}
