package com.ieumtour.member.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.ieumtour.support.MovableClockConfig.MovableClock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.util.ReflectionTestUtils;

class PasswordResetLimiterTest {

    private static final String EMAIL = "member@example.com";
    private final MovableClock clock = new MovableClock();
    private final PasswordResetLimiter limiter = new PasswordResetLimiter(clock);

    @Test
    @DisplayName("같은 주소로 요청 6건이 겹쳐도 5건만 허용한다")
    void countsConcurrentRequestsTogether() throws Exception {
        try (var pool = Executors.newFixedThreadPool(6)) {
            for (int round = 0; round < 100; round++) {
                String email = round + "@example.com";
                CyclicBarrier start = new CyclicBarrier(6);
                List<Future<Boolean>> results = new ArrayList<>();
                for (int i = 0; i < 6; i++) {
                    results.add(pool.submit(() -> {
                        start.await(5, TimeUnit.SECONDS);
                        return limiter.tryAcquire(email);
                    }));
                }
                int allowed = 0;
                for (Future<Boolean> result : results) {
                    if (result.get(5, TimeUnit.SECONDS)) {
                        allowed++;
                    }
                }
                assertThat(allowed).isEqualTo(5);
                assertThat(limiter.tryAcquire(email)).isFalse();
            }
        }
    }

    @Test
    @DisplayName("첫 요청에서 10분이 되기 직전 거절해도 정확히 10분이 되면 다시 5건을 허용한다")
    void expiresFromFirstRequestEvenAfterRejection() {
        assertThat(limiter.tryAcquire(EMAIL)).isTrue();
        clock.advance(Duration.ofMinutes(9));
        allow(EMAIL, 4);
        clock.advance(Duration.ofMinutes(1).minusNanos(1));
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();

        clock.advance(Duration.ofNanos(1));
        allow(EMAIL, 5);
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();
    }

    @Test
    @DisplayName("한 주소가 한도를 다 써도 다른 주소의 시도 횟수에는 영향이 없다")
    void countsEachEmailSeparately() {
        allow(EMAIL, 5);
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();
        allow("other@example.com", 5);
        assertThat(limiter.tryAcquire("other@example.com")).isFalse();
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();
    }

    @Test
    @DisplayName("1만 개가 차면 새 주소만 막고 만료된 한 자리만 다시 받는다")
    void reclaimsExpiredSlotAtCapacity() {
        assertThat(limiter.tryAcquire("old@example.com")).isTrue();
        clock.advance(Duration.ofMinutes(1));
        for (int i = 0; i < 9_998; i++) {
            assertThat(limiter.tryAcquire(i + "@example.com")).isTrue();
        }
        assertThat(limiter.tryAcquire(EMAIL)).isTrue();
        assertThat(limiter.tryAcquire("new@example.com")).isFalse();
        allow(EMAIL, 4);
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();

        clock.advance(Duration.ofMinutes(9));
        assertThat(limiter.tryAcquire("new@example.com")).isTrue();
        assertThat(limiter.tryAcquire("another@example.com")).isFalse();
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();
    }

    @Test
    @DisplayName("10분마다 실행하는 정리는 만료된 주소만 지우고 다른 주소의 한도는 유지한다")
    void scheduledCleanupRemovesOnlyExpiredRecords() throws Exception {
        Scheduled schedule = PasswordResetLimiter.class.getDeclaredMethod("cleanUp").getAnnotation(Scheduled.class);
        assertThat(schedule.timeUnit().toSeconds(schedule.fixedDelay())).isEqualTo(600);

        assertThat(limiter.tryAcquire("old@example.com")).isTrue();
        clock.advance(Duration.ofMinutes(1));
        allow(EMAIL, 5);
        clock.advance(Duration.ofMinutes(9));
        limiter.cleanUp();

        // 다시 요청하면 그때도 만료를 처리하므로, 정기 실행 직후에 남은 기록을 직접 확인한다.
        Map<?, ?> attempts = (Map<?, ?>) ReflectionTestUtils.getField(limiter, "attempts");
        assertThat(attempts).hasSize(1);
        assertThat(limiter.tryAcquire(EMAIL)).isFalse();
    }

    // 지정한 횟수만큼 한 건도 빠짐없이 허용하는지 확인한다.
    private void allow(String email, int count) {
        for (int i = 0; i < count; i++) {
            assertThat(limiter.tryAcquire(email)).isTrue();
        }
    }
}
