package com.ieumtour.reservation;

import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.reservation.service.ReservationAccessStore.IssuedToken;
import com.ieumtour.reservation.service.ReservationAccessStore.LookupResult;
import com.ieumtour.reservation.service.ReservationAccessStore.LookupStatus;
import com.ieumtour.support.MovableClockConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReservationAccessStoreTest {

    private static final String NO = "IE-261124-K7M3Q9";
    private static final Supplier<Optional<Long>> RIGHT_PHONE = () -> Optional.of(1L);
    private static final Supplier<Optional<Long>> WRONG_PHONE = Optional::empty;

    private MovableClockConfig.MovableClock clock;
    private ReservationAccessStore store;

    @BeforeEach
    void setUp() {
        clock = new MovableClockConfig.MovableClock();
        store = new ReservationAccessStore(clock);
    }

    @Test
    @DisplayName("발급한 토큰으로 그 예약을 확인할 수 있다")
    void verifyIssuedToken() {
        IssuedToken issued = store.issue(1L);

        assertThat(store.verify(issued.token(), 1L)).isTrue();
    }

    @Test
    @DisplayName("다른 예약의 토큰은 거절한다")
    void rejectOtherReservation() {
        IssuedToken issued = store.issue(1L);

        assertThat(store.verify(issued.token(), 2L)).isFalse();
    }

    @Test
    @DisplayName("없거나 비었거나 발급하지 않은 토큰은 거절한다")
    void rejectUnknownToken() {
        store.issue(1L);

        assertThat(store.verify(null, 1L)).isFalse();
        assertThat(store.verify("", 1L)).isFalse();
        assertThat(store.verify("abc", 1L)).isFalse();
    }

    @Test
    @DisplayName("토큰은 발급 후 30분이 되면 만료된다")
    void rejectExpiredToken() {
        IssuedToken issued = store.issue(1L);

        clock.advance(Duration.ofMinutes(29).plusSeconds(59));
        assertThat(store.verify(issued.token(), 1L)).isTrue();

        clock.advance(Duration.ofSeconds(1));
        assertThat(store.verify(issued.token(), 1L)).isFalse();
    }

    @Test
    @DisplayName("휴대폰이 맞으면 성공과 예약 ID를 돌려준다")
    void lookupSuccess() {
        LookupResult result = store.lookup(NO, RIGHT_PHONE);

        assertThat(result.status()).isEqualTo(LookupStatus.SUCCESS);
        assertThat(result.reservationId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("5번 틀리면 맞는 휴대폰으로도 조회할 수 없고 휴대폰 확인도 하지 않는다")
    void lockAfterFiveFailures() {
        failTimes(5);

        AtomicInteger checks = new AtomicInteger();
        LookupResult result = store.lookup(NO, () -> {
            checks.incrementAndGet();
            return Optional.of(1L);
        });

        assertThat(result.status()).isEqualTo(LookupStatus.LIMITED);
        assertThat(checks.get()).isZero();
    }

    @Test
    @DisplayName("잠금 10분이 지나면 다시 조회할 수 있고 실패는 1부터 센다")
    void unlockAfterTenMinutes() {
        failTimes(5);

        clock.advance(Duration.ofMinutes(10));

        failTimes(4);
        assertThat(store.lookup(NO, RIGHT_PHONE).status()).isEqualTo(LookupStatus.SUCCESS);
    }

    @Test
    @DisplayName("조회에 성공하면 쌓인 실패 횟수를 지운다")
    void successResetsFailures() {
        failTimes(4);
        store.lookup(NO, RIGHT_PHONE);

        failTimes(4);
        assertThat(store.lookup(NO, WRONG_PHONE).status()).isEqualTo(LookupStatus.FAILED);
    }

    @Test
    @DisplayName("마지막 실패에서 하루 지난 실패 기록은 청소로 지운다")
    void cleanUpOldFailures() {
        failTimes(3);

        clock.advance(Duration.ofDays(1));
        store.cleanUp();

        failTimes(2);
        assertThat(store.lookup(NO, WRONG_PHONE).status()).isEqualTo(LookupStatus.FAILED);
    }

    @Test
    @DisplayName("실패 기록이 1만 개 차면 새 번호는 막고, 하루 지난 기록을 지운 뒤에는 다시 받는다")
    void limitRecordCount() {
        for (int i = 0; i < 10_000; i++) {
            store.lookup("IE-" + i, WRONG_PHONE);
        }

        assertThat(store.lookup("IE-NEW", WRONG_PHONE).status()).isEqualTo(LookupStatus.LIMITED);

        clock.advance(Duration.ofDays(1));
        assertThat(store.lookup("IE-NEW", WRONG_PHONE).status()).isEqualTo(LookupStatus.FAILED);
    }

    @Test
    @DisplayName("실패 기록이 9,999개일 때 서로 다른 새 번호 10개가 동시에 와도 하나만 받는다")
    void concurrentNewNumbersStayWithinLimit() throws Exception {
        // 기록을 만드는 순간을 늦춰, 상한 확인과 추가 사이에 다른 요청이 끼어들 틈을 벌린다
        AtomicBoolean slow = new AtomicBoolean();
        Clock slowClock = mock(Clock.class);
        when(slowClock.instant()).thenAnswer(call -> {
            if (slow.get()) Thread.sleep(50);
            return clock.instant();
        });
        ReservationAccessStore slowStore = new ReservationAccessStore(slowClock);
        for (int i = 0; i < 9_999; i++) {
            slowStore.lookup("IE-" + i, WRONG_PHONE);
        }
        slow.set(true);

        List<Callable<LookupStatus>> requests = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String newNo = "IE-NEW" + i;
            requests.add(() -> slowStore.lookup(newNo, WRONG_PHONE).status());
        }
        List<LookupStatus> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(requests.size())) {
            for (Future<LookupStatus> future : pool.invokeAll(requests)) {
                statuses.add(future.get());
            }
        }

        assertThat(Collections.frequency(statuses, LookupStatus.FAILED)).isEqualTo(1);
        assertThat(Collections.frequency(statuses, LookupStatus.LIMITED)).isEqualTo(9);
    }

    @Test
    @DisplayName("같은 번호로 틀린 요청 10개가 동시에 와도 휴대폰 확인은 5번뿐이고 나머지는 막는다")
    void concurrentFailuresCheckOnlyFive() throws Exception {
        int requests = 10;
        AtomicInteger checks = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests);

        List<Future<LookupStatus>> futures = new ArrayList<>();
        for (int i = 0; i < requests; i++) {
            futures.add(pool.submit(() -> {
                start.await();
                return store.lookup(NO, () -> {
                    checks.incrementAndGet();
                    return Optional.empty();
                }).status();
            }));
        }
        start.countDown();

        List<LookupStatus> statuses = new ArrayList<>();
        for (Future<LookupStatus> future : futures) {
            statuses.add(future.get());
        }
        pool.shutdown();

        assertThat(statuses).filteredOn(s -> s == LookupStatus.FAILED).hasSize(5);
        assertThat(statuses).filteredOn(s -> s == LookupStatus.LIMITED).hasSize(5);
        assertThat(checks.get()).isEqualTo(5);
    }

    /** 같은 예약번호로 틀린 휴대폰 조회를 times번 하고, 모두 FAILED인지 본다. */
    private void failTimes(int times) {
        for (int i = 0; i < times; i++) {
            assertThat(store.lookup(NO, WRONG_PHONE).status()).isEqualTo(LookupStatus.FAILED);
        }
    }
}
