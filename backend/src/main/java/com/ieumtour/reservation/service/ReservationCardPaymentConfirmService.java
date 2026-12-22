package com.ieumtour.reservation.service;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.member.service.MemberService.LoginMember;
import com.ieumtour.reservation.dto.CardPaymentConfirmRequest;
import com.ieumtour.reservation.dto.CardPaymentResult;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ReservationCardPaymentConfirmService {
    private final ReservationCardPaymentService cards;
    private final CardPaymentGateway gateway;
    private final ReservationCardPaymentApprovalService approval;

    /** 승인 시작을 커밋한 요청만 잠금 없이 업체를 부른다. 응답을 못 받아도 다시 승인하지 않는다. */
    @Transactional(propagation = Propagation.NEVER)
    public CardPaymentResult confirm(String number, String token, LoginMember member, String orderId,
            CardPaymentConfirmRequest request) {
        ReservationCardPaymentService.Start start;
        try {
            start = cards.start(number, token, member, orderId, request);
        } catch (DataIntegrityViolationException e) {
            if (e.getCause() instanceof ConstraintViolationException violation
                    && "card_payment_attempt_payment_key_key".equals(violation.getConstraintName())) {
                throw new BusinessException(ReservationErrorCode.CARD_PAYMENT_CONFLICT);
            }
            throw e;
        }
        if (start.previous() != null) {
            return start.previous();
        }
        var order = start.order();
        CardPaymentGateway.Result result;
        try {
            result = gateway.confirm(order.getPaymentKey(), order.getOrderId(), order.getAmount(), order.getRequestId());
        } catch (RuntimeException e) {
            result = new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.CHECK_REQUIRED, null);
        }
        return approval.apply(order.getId(), result);
    }
}
