package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PARTIAL_CANCEL_UNAVAILABLE;
import static com.ieumtour.reservation.service.ReservationErrorCode.CARD_PAYMENT_UNAVAILABLE;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.AdminRefundCreateResult;
import com.ieumtour.reservation.dto.AdminRefundRequest;
import com.ieumtour.reservation.service.AdminRefundService.Partial;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminCardRefundService {
    private final AdminRefundService refunds;
    private final CardPaymentGateway gateway;

    /** 읽기와 등록 사이에만 업체에 묻는다. 호출한 쪽의 트랜잭션 안에서도 조회하지 않는다. */
    @Transactional(propagation = Propagation.NEVER)
    public AdminRefundCreateResult create(long reservationId, AdminRefundRequest.Create request, long adminId) {
        Partial partial = refunds.prepare(reservationId, request);
        if (partial == null) {
            return refunds.create(reservationId, request, adminId);
        }
        var card = partial.charge();
        if (!gateway.isAvailable()
                || !(gateway.lookup(card.paymentKey()) instanceof CardPaymentGateway.Payment payment)) {
            throw new BusinessException(CARD_PAYMENT_UNAVAILABLE);
        }
        if (!CardCancellationService.sameApproval(card, payment) || payment.balanceAmount() != card.amount()
                || !payment.partialCancelable()) {
            throw new BusinessException(CARD_PARTIAL_CANCEL_UNAVAILABLE);
        }
        return refunds.create(reservationId, request, adminId, new CheckedPartial(partial));
    }

    /** 조회에 성공한 이 서비스만 등록에 쓸 확인 결과를 만들 수 있다. */
    static final class CheckedPartial {
        final Partial partial;

        private CheckedPartial(Partial partial) {
            this.partial = partial;
        }
    }
}
