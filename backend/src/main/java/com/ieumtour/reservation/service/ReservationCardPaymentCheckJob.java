package com.ieumtour.reservation.service;

import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "ieum.card-payment.check-enabled", havingValue = "true", matchIfMissing = true)
class ReservationCardPaymentCheckJob {
    private static final PageRequest BATCH = PageRequest.of(0, 5);
    private final CardPaymentGateway gateway;
    private final CardPaymentAttemptRepository attempts;
    private final ReservationCardPaymentCheckService service;
    private final Clock clock;
    private long afterId;
    private Instant through;

    /** 기본 스케줄러는 그대로 두고, 카드 조회만 전용 스레드 한 개에서 실행한다. */
    @Bean(defaultCandidate = false)
    static ThreadPoolTaskScheduler cardPaymentScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("card-payment-");
        return scheduler;
    }

    /** 신규 카드 신청이 꺼져 있어도 이미 승인을 시작한 주문은 계속 확인한다. */
    @Scheduled(scheduler = "cardPaymentScheduler", initialDelay = 1, fixedDelay = 1, timeUnit = TimeUnit.MINUTES)
    void run() {
        if (!gateway.isAvailable()) {
            return;
        }
        var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        var ids = nextBatch(now);
        for (long id : ids) {
            try {
                service.check(id);
            } catch (RuntimeException e) {
                log.warn("카드 자동 조회 실패 id={} 예외={}", id, e.getClass().getSimpleName());
            }
        }
        afterId = ids.size() == BATCH.getPageSize() ? ids.getLast() : 0;
    }

    /** 한 바퀴의 기준 시각을 고정해 새 주문이 계속 늘어도 앞 번호로 돌아온다. */
    private List<Long> nextBatch(Instant now) {
        var after = now.minus(Duration.ofDays(1));
        var readyBy = now.minus(Duration.ofMinutes(2));
        if (afterId != 0 && !through.isAfter(readyBy)) {
            var remaining = attempts.findCheckIds(afterId, after, through, BATCH);
            if (!remaining.isEmpty()) {
                return remaining;
            }
        }
        var first = attempts.findCheckIds(0, after, readyBy, BATCH);
        through = readyBy;
        return first;
    }
}
