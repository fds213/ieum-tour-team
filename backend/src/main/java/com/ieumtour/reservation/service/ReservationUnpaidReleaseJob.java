package com.ieumtour.reservation.service;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.reservation.repository.ReservationRepository;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "ieum.unpaid-release.enabled", havingValue = "true")
class ReservationUnpaidReleaseJob {

    private final ReservationRepository repository;
    private final ReservationUnpaidReleaseService service;
    private final Clock clock;

    /** 매번 처음부터 검사해 앞 번호의 늦은 기한이나 지난 실행에서 실패한 예약도 다시 본다. */
    @Scheduled(initialDelay = 5, fixedDelay = 5, timeUnit = TimeUnit.MINUTES)
    void run() {
        var now = KoreaTime.toApi(clock.instant());
        var dueBefore = ReservationStatusPolicy.dueBefore(now);
        if (dueBefore.isEmpty()) {
            return;
        }
        long afterId = 0;
        while (true) {
            var ids = repository.findUnpaidCandidates(afterId, dueBefore.get(), now.toLocalDate());
            if (ids.isEmpty()) {
                return;
            }
            for (long id : ids) {
                try {
                    service.releaseIfOverdue(id);
                } catch (RuntimeException e) {
                    log.error("미입금 자동 해제 실패. 다음 검사에서 재시도합니다. 예약 ID={}, 오류={}",
                            id, e.getClass().getSimpleName());
                }
            }
            afterId = ids.getLast();
        }
    }
}
