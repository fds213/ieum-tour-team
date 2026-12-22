package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.TaskSchedulerRouter;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;

@SpringBootTest(properties = "ieum.unpaid-release.enabled=true")
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/reservation/apply-fixtures.sql"}, statements = """
        insert into reservation (id, reservation_no, product_id, departure_id, channel, payment_plan, payment_method,
            booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant, total_amount, deposit_amount,
            deposit_due_at)
        select n, 'TEST-' || n, 401, 4001, 'WEB', 'FULL', 'CARD', '시험', '01000000000',
               'test@example.test', 1, 0, 0, 100000, 30000, '2026-12-03 12:00+09'
        from generate_series(81, 88) n;
        insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                expires_at, status, payment_key, request_id, confirm_started_at)
        select id, id, 'order-' || id, 'FULL', 100000, now(), now(), 'CONFIRMING',
               'test-' || id, gen_random_uuid(), '2026-12-01 12:00+09' from reservation where id between 81 and 87;
        """)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
        executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
class ReservationCardPaymentScheduleTest {
    private static final Failure TIMEOUT = new Failure(FailureType.CHECK_REQUIRED, null);
    @Autowired ConfigurableApplicationContext context;
    @Autowired CardPaymentAttemptRepository attempts;
    @Autowired ReservationCardPaymentCheckService checks;
    @Autowired MovableClock clock;
    @Autowired JdbcTemplate db;
    @MockitoBean CardPaymentGateway gateway;
    private final List<String> calls = new ArrayList<>();

    /** 일곱 건 모두 응답이 오지 않아 다음 조회 대상에 계속 남는다. */
    @BeforeEach
    void start() {
        // 시험이 길어져도 직접 실행과 정기 실행이 겹치지 않게 한다.
        task(1).cancel(false);
        task(5).cancel(false);
        clock.reset();
        clock.advance(Duration.ofMinutes(2));
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup(any())).thenAnswer(call -> {
            calls.add(call.getArgument(0));
            return TIMEOUT;
        });
    }

    /** 각 시험은 첫 묶음부터 시작한다. */
    private ReservationCardPaymentCheckJob newJob() {
        return new ReservationCardPaymentCheckJob(gateway, attempts, checks, clock);
    }

    @Test
    @DisplayName("앞 다섯 건이 미확정이어도 다음 실행은 뒤부터 조회하고 끝나면 앞으로 돌아온다")
    void batches() {
        var job = newJob();
        job.run();
        assertThat(calls).containsExactly("test-81", "test-82", "test-83", "test-84", "test-85");
        calls.clear();
        job.run();
        assertThat(calls).containsExactly("test-86", "test-87");
        calls.clear();
        job.run();
        assertThat(calls).containsExactly("test-81", "test-82", "test-83", "test-84", "test-85");
    }

    @Test
    @DisplayName("다음 묶음이 전부 끝났으면 빈 실행 없이 처음으로 돌아온다")
    void finishedTail() {
        var job = newJob();
        job.run();
        db.update("update card_payment_attempt set status='FAILED' where id > 85");
        calls.clear();
        job.run();
        assertThat(calls).containsExactly("test-81", "test-82", "test-83", "test-84", "test-85");
    }

    @Test
    @DisplayName("조회 도중 2분이 된 새 주문은 다음 바퀴에 포함해 앞 번호를 계속 미루지 않는다")
    void newlyDue() {
        db.update("update card_payment_attempt set confirm_started_at=confirm_started_at+interval '1 minute' where id=87");
        var job = newJob();
        job.run();
        calls.clear();
        clock.advance(Duration.ofMinutes(1));
        job.run();
        assertThat(calls).containsExactly("test-86");
        calls.clear();
        job.run();
        job.run();
        assertThat(calls).containsExactly("test-81", "test-82", "test-83", "test-84", "test-85", "test-86", "test-87");
    }

    @Test
    @DisplayName("한 묶음 도중에 승인 시작 24시간이 되면 뒤 주문은 업체에 보내지 않는다")
    void expiresDuringLookup() {
        clock.advance(Duration.ofHours(24).minusMinutes(3));
        doAnswer(call -> {
            calls.add(call.getArgument(0));
            clock.advance(Duration.ofMinutes(1));
            return TIMEOUT;
        }).when(gateway).lookup("test-81");
        newJob().run();
        assertThat(calls).containsExactly("test-81");
    }

    @Test
    @DisplayName("새 바퀴의 첫 조회가 실패해도 복구 뒤 앞 번호부터 다시 읽는다")
    void failedRestartOfRound() {
        db.update("update card_payment_attempt set confirm_started_at=confirm_started_at+interval '1 minute' where id>85");
        var repository = mock(CardPaymentAttemptRepository.class, delegatesTo(attempts));
        var job = new ReservationCardPaymentCheckJob(gateway, repository, checks, clock);
        job.run();
        calls.clear();
        clock.advance(Duration.ofMinutes(1));
        doThrow(new IllegalStateException()).when(repository)
                .findCheckIds(eq(0L), any(), eq(clock.instant().minusSeconds(120)), any());
        assertThatThrownBy(job::run).isInstanceOf(IllegalStateException.class);
        clock.advance(Duration.ofMinutes(1));
        job.run();
        assertThat(calls).containsExactly("test-81", "test-82", "test-83", "test-84", "test-85");
    }

    @Test
    @DisplayName("한 묶음 뒤 다시 시작해도 DB에 남은 앞과 뒤 주문을 모두 조회한다")
    void restart() {
        var server = new ApplicationContextRunner()
                .withBean(Clock.class, () -> clock)
                .withBean(CardPaymentGateway.class, () -> gateway)
                .withBean(CardPaymentAttemptRepository.class, () -> attempts)
                .withBean(ReservationCardPaymentCheckService.class, () -> checks)
                .withUserConfiguration(ReservationCardPaymentCheckJob.class);
        server.run(first -> first.getBean(ReservationCardPaymentCheckJob.class).run());
        assertThat(calls).hasSize(5);
        calls.clear();
        server.run(restarted -> {
            var job = restarted.getBean(ReservationCardPaymentCheckJob.class);
            job.run();
            job.run();
        });
        assertThat(calls).containsExactly("test-81", "test-82", "test-83", "test-84", "test-85", "test-86", "test-87");
    }

    /** 실제 등록된 작업과 스케줄러 선택을 유지하고 첫 실행 시각만 앞당긴다. */
    private ScheduledTask task(long minutes) {
        var delay = Duration.ofMinutes(minutes);
        return context.getBean(ScheduledAnnotationBeanPostProcessor.class).getScheduledTasks().stream()
                .filter(t -> t.getTask() instanceof FixedDelayTask f && f.getIntervalDuration().equals(delay)
                        && f.getInitialDelayDuration().equals(delay))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("카드 조회가 응답을 기다리는 중에도 기한을 넘긴 다른 예약은 자동 해제된다")
    void independent() throws Exception {
        assertThat(context.getBean("taskScheduler", TaskScheduler.class))
                .isNotSameAs(context.getBean("cardPaymentScheduler", TaskScheduler.class));
        clock.advance(Duration.ofHours(6));
        db.update("update reservation set deposit_due_at='2026-12-01 17:00+09' where id=88");
        var started = new CountDownLatch(1);
        var respond = new CountDownLatch(1);
        doAnswer(call -> {
            started.countDown();
            assertThat(respond.await(15, TimeUnit.SECONDS)).isTrue();
            return TIMEOUT;
        }).when(gateway).lookup("test-81");
        var router = new TaskSchedulerRouter();
        router.setBeanFactory(context.getBeanFactory());
        var card = router.schedule(task(1).getTask().getRunnable(), Instant.now());
        try {
            assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
            router.schedule(task(5).getTask().getRunnable(), Instant.now()).get(5, TimeUnit.SECONDS);
            assertThat(db.queryForObject("select status from reservation where id=88", String.class))
                    .isEqualTo("CANCELLED");
            assertThat(db.queryForObject("select reserved_pax from travel_departure where id=4001", Integer.class))
                    .isEqualTo(4);
            assertThat(card.isDone()).isFalse();
        } finally {
            respond.countDown();
            card.get(10, TimeUnit.SECONDS);
            router.destroy();
        }
    }
}
