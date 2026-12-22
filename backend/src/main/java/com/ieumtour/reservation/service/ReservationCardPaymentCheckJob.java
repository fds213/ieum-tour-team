package com.ieumtour.reservation.service;

import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "ieum.card-payment.check-enabled", havingValue = "true", matchIfMissing = true)
class ReservationCardPaymentCheckJob {
    private final CardPaymentGateway gateway;
    private final CardPaymentAttemptRepository attempts;
    private final ReservationCardPaymentCheckService service;
    private final Clock clock;

    /** 신규 카드 신청이 꺼져 있어도 이미 승인을 시작한 주문은 계속 확인한다. */
    @Scheduled(initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void run() {
        if (!gateway.isAvailable()) {
            return;
        }
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        for (long id : attempts.findCheckIds(now.minus(Duration.ofDays(1)), now.minus(Duration.ofMinutes(2)))) {
            try {
                service.check(id);
            } catch (RuntimeException e) {
                log.warn("카드 자동 조회 실패 id={} 예외={}", id, e.getClass().getSimpleName());
            }
        }
    }
}
