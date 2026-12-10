package com.ieumtour.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.product.service.DepartureSeatService;
import com.ieumtour.product.service.ProductErrorCode;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;

/**
 * 좌석 잡기·풀기(이슈 #14)를 진짜 PostgreSQL로 시험한다. 데이터는 시험마다 {@code product/seat-fixtures.sql}로 넣고 지운다.
 * 시험 클래스에 {@code @Transactional}을 붙이지 않는다 — 붙이면 스레드끼리 데이터를 못 보고, 트랜잭션 없이 부르는 시험도 할 수 없다.
 * 시계: 2026-12-01 12:00 한국 시간({@link FixedClockConfig}).
 */
@SpringBootTest
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/product/seat-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/product/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class DepartureSeatServiceTest {

    @Autowired
    DepartureSeatService seatService;

    @Autowired
    DepartureRepository departureRepository;

    @Autowired
    TransactionTemplate tx;
    
    @Autowired
    PlatformTransactionManager txManager;

    @Autowired
    JdbcTemplate jdbc;

    /** 예약 쪽이 트랜잭션을 연 것처럼, 트랜잭션 안에서 부른다. */
    void inTx(Runnable work) {
        tx.executeWithoutResult(status -> work.run());
    }

    /** DB에 저장된 예약 인원. */
    int reservedPax(long departureId) {
        return departureRepository.findById(departureId).orElseThrow().getReservedPax();
    }

    /** 업무 오류가 나고 그 코드가 맞는지 확인한다. */
    void assertError(ThrowingCallable call, ProductErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(code);
    }

    // ── 손님 신청 occupySeats ──

    @Test
    @DisplayName("정원 1에 두 사람이 동시에 신청하면 한 명만 성공하고 예약 인원은 1이다")
    void concurrent() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger notBookable = new AtomicInteger();

        for (int i = 0; i < 2; i++) {
            pool.submit(() -> {
                start.await();
                try {
                    inTx(() -> seatService.occupySeats(3001L, 1));
                    success.incrementAndGet();
                } catch (BusinessException e) {
                    if (e.getErrorCode() == ProductErrorCode.DEPARTURE_NOT_BOOKABLE) {
                        notBookable.incrementAndGet();
                    }
                }
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();

        assertThat(success.get()).isEqualTo(1);
        assertThat(notBookable.get()).isEqualTo(1);
        assertThat(reservedPax(3001L)).isEqualTo(1);
    }
    
    @Test
    @DisplayName("예약 쪽이 출발건을 미리 읽은 뒤 다른 신청이 마지막 자리를 잡으면, 잠근 뒤 최신 값으로 보고 DEPARTURE_NOT_BOOKABLE")
    void readBeforeLock() {
        TransactionTemplate other = new TransactionTemplate(txManager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        assertError(() -> inTx(() -> {
            departureRepository.findById(3001L);                                  // ① A가 미리 읽음(예약 인원 0)
            other.executeWithoutResult(s -> seatService.occupySeats(3001L, 1));   // ② B가 마지막 자리를 잡고 커밋
            seatService.occupySeats(3001L, 1);                                    // ③ A가 잡으려 함
        }), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        assertThat(reservedPax(3001L)).isEqualTo(1);
    }

    @Test
    @DisplayName("남은 자리가 1이면 1석을 잡을 수 있고 예약 인원이 20이 된다")
    void lastSeat() {
        inTx(() -> seatService.occupySeats(3002L, 1));
        assertThat(reservedPax(3002L)).isEqualTo(20);
    }

    @Test
    @DisplayName("남은 자리가 1인데 2석을 잡으면 DEPARTURE_FULL이고 예약 인원은 그대로다")
    void moreThanRemaining() {
        assertError(() -> inTx(() -> seatService.occupySeats(3002L, 2)), ProductErrorCode.DEPARTURE_FULL);
        assertThat(reservedPax(3002L)).isEqualTo(19);
    }

    @Test
    @DisplayName("남은 자리가 0이면 DEPARTURE_NOT_BOOKABLE이고 예약 인원은 그대로다")
    void noSeat() {
        assertError(() -> inTx(() -> seatService.occupySeats(3003L, 1)), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        assertThat(reservedPax(3003L)).isEqualTo(20);
    }

    @Test
    @DisplayName("마감일시 1초 전이면 잡힌다")
    void justBeforeDeadline() {
        inTx(() -> seatService.occupySeats(3004L, 1));
        assertThat(reservedPax(3004L)).isEqualTo(6);
    }

    @Test
    @DisplayName("마감일시가 지금이면 이미 마감이라 DEPARTURE_NOT_BOOKABLE")
    void atDeadline() {
        assertError(() -> inTx(() -> seatService.occupySeats(3005L, 1)), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        assertThat(reservedPax(3005L)).isEqualTo(5);
    }

    @Test
    @DisplayName("행사취소·예약마감 출발건은 손님이 잡을 수 없다")
    void notOpenStatus() {
        assertError(() -> inTx(() -> seatService.occupySeats(3006L, 1)), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        assertError(() -> inTx(() -> seatService.occupySeats(3007L, 1)), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
    }

    @Test
    @DisplayName("최대 인원이 빈 출발건은 인원 제한 없이 잡힌다")
    void noMaxPax() {
        inTx(() -> seatService.occupySeats(3009L, 30));
        assertThat(reservedPax(3009L)).isEqualTo(35);
    }

    @Test
    @DisplayName("최대 인원이 빈 출발건도 마감일시가 지나면 DEPARTURE_NOT_BOOKABLE")
    void noMaxPaxAfterDeadline() {
        assertError(() -> inTx(() -> seatService.occupySeats(3010L, 1)), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        assertThat(reservedPax(3010L)).isEqualTo(5);
    }

    // ── 관리자 인원 늘리기 occupySeatsByAdmin ──

    @Test
    @DisplayName("관리자도 행사취소 출발건에는 자리를 잡을 수 없다")
    void adminCancelled() {
        assertError(() -> inTx(() -> seatService.occupySeatsByAdmin(3006L, 1)), ProductErrorCode.DEPARTURE_NOT_BOOKABLE);
        assertThat(reservedPax(3006L)).isEqualTo(5);
    }

    @Test
    @DisplayName("관리자는 예약마감·마감일시 지난 출발건에도 자리를 잡는다")
    void adminIgnoresDeadline() {
        inTx(() -> seatService.occupySeatsByAdmin(3007L, 2));
        inTx(() -> seatService.occupySeatsByAdmin(3008L, 2));
        assertThat(reservedPax(3007L)).isEqualTo(7);
        assertThat(reservedPax(3008L)).isEqualTo(7);
    }

    @Test
    @DisplayName("관리자는 정원을 넘겨서도 자리를 잡는다(#110)")
    void adminOverCapacity() {
        inTx(() -> seatService.occupySeatsByAdmin(3003L, 2));
        assertThat(reservedPax(3003L)).isEqualTo(22);
    }

    // ── 자리 풀기 releaseSeats ──

    @Test
    @DisplayName("예약 인원만큼 풀면 0이 된다")
    void releaseAll() {
        inTx(() -> seatService.releaseSeats(3007L, 5));
        assertThat(reservedPax(3007L)).isEqualTo(0);
    }

    @Test
    @DisplayName("예약 인원보다 많이 풀면 IllegalStateException이고 예약 인원은 그대로다")
    void releaseTooMany() {
        assertThatThrownBy(() -> inTx(() -> seatService.releaseSeats(3007L, 6)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(reservedPax(3007L)).isEqualTo(5);
    }

    // ── 공통 ──

    @Test
    @DisplayName("seats가 0이면 아무것도 바뀌지 않는다")
    void zeroSeats() {
        inTx(() -> seatService.occupySeats(3003L, 0));
        inTx(() -> seatService.releaseSeats(3007L, 0));
        assertThat(reservedPax(3003L)).isEqualTo(20);
        assertThat(reservedPax(3007L)).isEqualTo(5);
    }

    @Test
    @DisplayName("seats가 음수면 IllegalArgumentException")
    void negativeSeats() {
        assertThatThrownBy(() -> inTx(() -> seatService.occupySeats(3002L, -1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> inTx(() -> seatService.occupySeatsByAdmin(3002L, -1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> inTx(() -> seatService.releaseSeats(3002L, -1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ── 예약보다 먼저 잠그기 lockDeparture ──

    @Test
    @DisplayName("한 트랜잭션이 출발건을 잠그고 있으면 다른 신청은 DB 잠금에서 기다리다가, 그 트랜잭션이 끝난 뒤 잡는다")
    void lockDepartureBlocksOthers() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch finishFirst = new CountDownLatch(1);
        try {
            // 첫 트랜잭션: 잠근 채로 시험이 끝내라고 할 때까지 붙든다
            Future<?> first = pool.submit(() -> {
                inTx(() -> {
                    seatService.lockDeparture(3002L);
                    locked.countDown();
                    await(finishFirst);
                });
                return null;
            });
            // 두 번째 트랜잭션: 같은 출발건의 좌석을 잡으려 한다
            Future<?> second = pool.submit(() -> {
                await(locked);
                secondStarted.countDown();
                inTx(() -> seatService.occupySeats(3002L, 1));
                return null;
            });

            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(secondStarted.await(5, TimeUnit.SECONDS)).isTrue();
            // 시간으로 짐작하지 않고, 두 번째가 DB 잠금에서 실제로 기다리는 것을 본다
            assertThat(waitsOnRowLock()).isTrue();
            assertThat(second.isDone()).isFalse();
            assertThat(reservedPax(3002L)).isEqualTo(19);

            finishFirst.countDown();
            first.get(5, TimeUnit.SECONDS);     // 작업 안의 예외는 여기서 원인과 함께 드러난다
            second.get(5, TimeUnit.SECONDS);
            assertThat(reservedPax(3002L)).isEqualTo(20);
        } finally {
            finishFirst.countDown();            // 앞에서 실패해도 첫 트랜잭션이 끝나게 한다
            pool.shutdownNow();
        }
    }

    /** 이 DB에서 행 잠금을 기다리는 연결이 생길 때까지 최대 5초 본다(PostgreSQL pg_stat_activity — 시험 전용 확인). */
    boolean waitsOnRowLock() throws InterruptedException {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < until) {
            Integer waiting = jdbc.queryForObject(
                    "select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
                    Integer.class);
            if (waiting != null && waiting > 0) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    /** 래치를 최대 5초 기다리고, 넘기면 실패로 끝낸다(남은 스레드가 끝없이 기다리지 않게). */
    static void await(CountDownLatch latch) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("래치를 5초 안에 받지 못했습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("출발건을 잠근 같은 트랜잭션에서 좌석을 풀면 기다리지 않고 풀린다")
    void lockDepartureThenRelease() {
        inTx(() -> {
            seatService.lockDeparture(3002L);
            seatService.releaseSeats(3002L, 19);
        });
        assertThat(reservedPax(3002L)).isZero();
    }

    @Test
    @DisplayName("lockDeparture는 상태를 보지 않아 행사취소 출발건도 잠그고, 없는 출발건은 DEPARTURE_NOT_FOUND")
    void lockDepartureAnyStatus() {
        inTx(() -> seatService.lockDeparture(3006L));
        assertError(() -> inTx(() -> seatService.lockDeparture(9999L)), ProductErrorCode.DEPARTURE_NOT_FOUND);
    }

    @Test
    @DisplayName("lockDeparture를 트랜잭션 없이 부르면 IllegalTransactionStateException")
    void lockDepartureWithoutTransaction() {
        assertThatThrownBy(() -> seatService.lockDeparture(3002L))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @DisplayName("없는 출발건은 DEPARTURE_NOT_FOUND")
    void notFound() {
        assertError(() -> inTx(() -> seatService.occupySeats(9999L, 1)), ProductErrorCode.DEPARTURE_NOT_FOUND);
    }

    @Test
    @DisplayName("트랜잭션 없이 부르면 IllegalTransactionStateException이고 예약 인원은 그대로다")
    void withoutTransaction() {
        assertThatThrownBy(() -> seatService.occupySeats(3002L, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(reservedPax(3002L)).isEqualTo(19);
    }
}
