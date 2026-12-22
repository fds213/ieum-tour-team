package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CHECK_REQUIRED;
import static com.ieumtour.reservation.entity.CardPaymentAttempt.Status.CONFIRMING;

import com.ieumtour.reservation.entity.CardPaymentAttempt;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ReservationCardPaymentCheckService {
    private final CardPaymentAttemptRepository attempts;
    private final CardPaymentGateway gateway;
    private final ReservationCardPaymentApprovalService approval;
    private final Clock clock;

    /** 앞선 조회가 길어졌다면 그사이 끝났거나 하루가 지난 주문은 건너뛴다. */
    void check(long id) {
        var order = attempts.findById(id);
        if (order != null && (order.getStatus() == CONFIRMING || order.getStatus() == CHECK_REQUIRED)
                && order.getConfirmStartedAt().isAfter(clock.instant().minus(Duration.ofDays(1)))) {
            approval.apply(id, lookup(order));
        }
    }

    /** 조회가 예외로 끝나도 응답이 없는 주문으로 기록한다. */
    private CardPaymentGateway.Result lookup(CardPaymentAttempt order) {
        try {
            return gateway.lookup(order.getPaymentKey());
        } catch (RuntimeException e) {
            return new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.CHECK_REQUIRED, null);
        }
    }
}
