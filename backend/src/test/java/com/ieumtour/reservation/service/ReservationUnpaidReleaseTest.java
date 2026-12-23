package com.ieumtour.reservation.service;

import static com.ieumtour.reservation.entity.ReservationStatus.CANCELLED;
import static com.ieumtour.reservation.entity.ReservationStatus.CONFIRMED;
import static com.ieumtour.reservation.entity.ReservationStatus.REQUESTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.AdminDepartureCancelRequest;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.service.AdminDepartureService;
import com.ieumtour.reservation.dto.AdminPaymentRequest;
import com.ieumtour.reservation.dto.AdminReservationStatusRequest;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.support.TestcontainersConfig;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(TestcontainersConfig.class)
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql", "/reservation/apply-cleanup.sql"},
        statements = "delete from site_setting where setting_key = 'infant_occupies_seat'", executionPhase = AFTER_TEST_METHOD)
class ReservationUnpaidReleaseTest {

    @Autowired ReservationUnpaidReleaseService release;
    @Autowired ReservationRepository repository;
    @Autowired AdminReservationService admin;
    @Autowired AdminPaymentService payments;
    @Autowired AdminDepartureService departures;
    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @MockitoSpyBean Clock clock;
    private ReservationUnpaidReleaseJob job;
    private final Runnable cancelUnpaid = () -> release.releaseIfOverdue(7101);

    /** 12월 3일 기한인 성인 둘·아동 하나, 다른 예약 몫까지 출발건에 다섯 자리가 잡혀 있다. */
    @BeforeEach
    void prepare() {
        at("04T18:00:00");
        job = new ReservationUnpaidReleaseJob(repository, release, clock);
        jdbc.update("update reservation set status = 'CANCELLED' where id <> 7101");
        jdbc.update("update reservation set updated_by = 9001, pax_child = 1, pax_infant = 0 where id = 7101");
    }

    /** 시험할 시각을 2026년 12월 한국 시각으로 고정한다. */
    private void at(String time) {
        doReturn(OffsetDateTime.parse("2026-12-" + time + "+09:00").toInstant()).when(clock).instant();
    }

    @Test
    @DisplayName("시험 설정을 덮기 전 서버도 환경 변수가 없으면 자동 해제를 끈다")
    void defaultOff() {
        var yaml = new YamlPropertiesFactoryBean();
        yaml.setResources(new ClassPathResource("application.yml"));
        var setting = yaml.getObject().getProperty("ieum.unpaid-release.enabled");
        var env = new MockEnvironment();
        assertThat(env.resolveRequiredPlaceholders(setting)).isEqualTo("false");
        env.setProperty("UNPAID_RELEASE_ENABLED", "true");
        assertThat(env.resolveRequiredPlaceholders(setting)).isEqualTo("true");
    }

    @Test
    @DisplayName("시험에서는 자동 실행을 끄고 기존 예약은 설정을 바꿔도 저장된 기한 뒤 첫 평일 18시부터 한 번만 해제한다")
    void boundary(@Autowired ApplicationContext context) {
        assertThat(context.getBeansOfType(ReservationUnpaidReleaseJob.class)).isEmpty();
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('unpaid_release_days', '30')");
        for (String time : new String[]{"03T23:59:58", "03T23:59:59", "03T23:59:59.500", "04T00:00:00", "04T17:59:59.999"}) {
            at(time);
            job.run();
            cancelUnpaid.run();
            check("REQUESTED", "UNPAID", 5, 0);
        }
        at("04T18:00:00");
        job.run();
        job.run();
        cancelUnpaid.run();
        check("CANCELLED", "UNPAID", 2, 1);
        assertThat(jdbc.queryForObject("select updated_by from reservation where id = 7101", Long.class)).isNull();
        assertThat(jdbc.queryForMap("select * from reservation_status_history"))
                .containsEntry("field", "STATUS").containsEntry("from_value", "REQUESTED")
                .containsEntry("to_value", "CANCELLED").containsEntry("changed_by_type", "SYSTEM")
                .containsEntry("changed_by_id", null).containsEntry("reason", "첫 입금 기한 경과");
        assertThat(jdbc.queryForObject("select created_at from reservation_status_history", OffsetDateTime.class)
                .toInstant()).isEqualTo(clock.instant());
    }

    @ParameterizedTest
    @CsvSource({"04T15:00,04T17:59:59,04", "04T17:59:59,04T17:59:59,04", "04T18:00,04T18:05,07",
            "04T18:01,05T18:00,07", "05T15:00,06T18:00,07", "05T15:00,07T17:59:59,07", "25T15:00,25T17:59:59,25"})
    @DisplayName("마감 뒤 첫 평일 18시에 해제한다. 토·일은 건너뛰고 금요일인 성탄절은 포함한다")
    void weekday(String due, String waiting, String day) {
        jdbc.update("update travel_departure set departure_date='2026-12-28', return_date='2026-12-30' where id=1011");
        jdbc.update("update reservation set deposit_due_at=? where id=7101", OffsetDateTime.parse("2026-12-" + due + "+09:00"));
        at(waiting);
        job.run();
        cancelUnpaid.run();
        check("REQUESTED", "UNPAID", 5, 0);
        at(day + "T18:00:00");
        job.run();
        check("CANCELLED", "UNPAID", 2, 1);
    }

    @ParameterizedTest
    @CsvSource({"2, 3", "0, 5"})
    @DisplayName("유아가 없는 예약은 저장된 확보 좌석 수(0 포함)만큼 미입금 자동 해제에서 돌려준다")
    void savedOccupiedSeats(int saved, int remaining) {
        jdbc.update("update reservation set occupied_seats = ? where id = 7101", saved);
        job.run();
        check("CANCELLED", "UNPAID", remaining, 1);
    }

    @ParameterizedTest
    @CsvSource({"false,true,2", "true,false,3"})
    @DisplayName("유아 좌석 설정이 바뀌어도 성인 한 명과 유아 한 명의 예약과 같은 출발건의 다른 한 자리를 지킨다")
    void infantSeats(String before, String after, int seats) {
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', ?)", before);
        jdbc.update("update reservation set pax_adult = 1, pax_child = 0, pax_infant = 1 where id = 7101");
        jdbc.update("update reservation set status = 'CONFIRMED' where id = 7105");
        jdbc.update("update travel_departure set reserved_pax = ? where id = 1011", seats);
        jdbc.update("update site_setting set setting_value = ? where setting_key = 'infant_occupies_seat'", after);
        job.run();
        cancelUnpaid.run();
        check("REQUESTED", "UNPAID", seats, 0);
        assertThat(repository.findUnpaidCandidates(0, clock.instant(), LocalDate.now(clock))).isEmpty();
    }

    @Test
    @DisplayName("늦게 만료되는 앞 번호도 다음 검사에서 찾고 유아 미포함 설정에서도 성인과 아동의 세 자리를 돌려준다")
    void restart() {
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false')");
        jdbc.update("""
                update reservation set status = 'REQUESTED', payment_plan = 'DEPOSIT',
                deposit_due_at = '2026-11-30 23:59:59+09', balance_due_at = '2026-12-06 23:59:59+09' where id = 7105
                """); // 신청 당일(0일) 기한
        at("01T18:00:00");
        job.run();
        check("REQUESTED", "UNPAID", 4, 0);
        at("04T18:00:00");
        job.run();
        new ReservationUnpaidReleaseJob(repository, release, clock).run();
        check("CANCELLED", "UNPAID", 1, 1);
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history", Integer.class)).isEqualTo(2);
    }

    @Test
    @DisplayName("자동 해제를 켜면 첫 묶음에서 예약이 취소돼도 101번째 예약을 건너뛰지 않는다")
    void nextBatch() {
        jdbc.update("""
                insert into reservation (id, reservation_no, departure_id, product_id, channel, payment_plan,
                    booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant,
                    total_amount, deposit_amount, deposit_due_at, requested_at)
                select n, 'TEST-' || n, departure_id, product_id, channel, payment_plan,
                    booker_name, booker_phone, booker_email, 1, 0, 0,
                    case when n = 7300 then 1000 else 0 end, 0, deposit_due_at, requested_at
                from reservation cross join generate_series(7201, 7300) n where id = 7101
                """);
        new ApplicationContextRunner().withPropertyValues("ieum.unpaid-release.enabled=true")
                .withBean(ReservationRepository.class, () -> repository)
                .withBean(ReservationUnpaidReleaseService.class, () -> release)
                .withBean(Clock.class, () -> clock)
                .withUserConfiguration(ReservationUnpaidReleaseJob.class)
                .run(context -> context.getBean(ReservationUnpaidReleaseJob.class).run());
        check("CANCELLED", "UNPAID", 1, 1);
        assertThat(jdbc.queryForList("select reservation_id from reservation_status_history order by id", Long.class))
                .containsExactly(7101L, 7300L);
    }

    @Test
    @DisplayName("출발 전날 마감이면 평일인 출발일 18시에 해제하고 출발일이 이미 지났으면 유지한다")
    void departureDate() {
        jdbc.update("update reservation set deposit_due_at = '2026-12-09 23:59:59+09' where id = 7101");
        jdbc.update("""
                update reservation set status = 'REQUESTED', requested_at = '2026-12-10 09:00+09',
                deposit_due_at = '2026-12-10 23:59:59+09' where id = 7105
                """);
        at("10T18:00:00");
        job.run();
        check("CANCELLED", "UNPAID", 2, 1);
        at("11T18:00:00");
        new ReservationUnpaidReleaseJob(repository, release, clock).run();
        release.releaseIfOverdue(7105);
        assertThat(jdbc.queryForObject("select status from reservation where id = 7105", String.class)).isEqualTo("REQUESTED");
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history", Integer.class)).isEqualTo(1);
        check("CANCELLED", "UNPAID", 2, 1);
    }

    @ParameterizedTest
    @CsvSource({"CONFIRMED,UNPAID", "CANCEL_REQUESTED,UNPAID", "REQUESTED,DEPOSIT_PAID",
            "REQUESTED,PAID", "REQUESTED,REFUND_PENDING", "REQUESTED,REFUNDED"})
    @DisplayName("잠근 뒤 예약접수·입금대기가 아니면 상태·이력·좌석을 유지한다")
    void excludedStatus(String status, String payment) {
        jdbc.update("update reservation set status = ?, payment_status = ? where id = 7101", status, payment);
        cancelUnpaid.run();
        check(status, payment, 5, 0);
    }

    @Test
    @DisplayName("전액 방식의 총액이나 예약금 방식의 예약금이 0원이면 해제하지 않는다")
    void free() {
        jdbc.update("update reservation set total_amount = 0 where id = 7101");
        job.run();
        check("REQUESTED", "UNPAID", 5, 0);
        jdbc.update("""
                update reservation set total_amount = 10000, payment_plan = 'DEPOSIT',
                deposit_amount = 0, balance_due_at = '2026-12-05 23:59:59+09' where id = 7101
                """);
        job.run();
        check("REQUESTED", "UNPAID", 5, 0);
    }

    @Test
    @DisplayName("입금대기여도 추가요금만 받은 예약과 모든 입금을 정정한 예약은 유지한다")
    void paymentRecords() {
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (7101, 'EXTRA', 'BANK_TRANSFER', 5000, now())
                """);
        job.run();
        check("REQUESTED", "UNPAID", 5, 0);
        jdbc.update("delete from payment where reservation_id = 7101");
        payments.voidPayment(7101, pay(), "중복", 9001);
        job.run();
        check("REQUESTED", "UNPAID", 5, 2);
    }

    @Test
    @DisplayName("첫 건의 좌석 반환 실패만 되돌리고 다음 건은 처리한 뒤 다음 검사 때 다시 시도한다")
    void retry() {
        jdbc.update("update travel_departure set reserved_pax = 1 where id = 1011");
        jdbc.update("update reservation set status = 'REQUESTED' where id = 7105");
        job.run();
        check("REQUESTED", "UNPAID", 0, 0);
        assertThat(jdbc.queryForObject("select reservation_id from reservation_status_history", Long.class)).isEqualTo(7105);
        jdbc.update("update travel_departure set reserved_pax = 3 where id = 1011");
        job.run();
        check("CANCELLED", "UNPAID", 0, 1);
    }

    @ParameterizedTest
    @CsvSource({"입금,true", "입금,false", "확정,true", "확정,false"})
    @DisplayName("입금 등록이나 확정이 먼저면 좌석을 유지하고 해제가 먼저면 입금·확정은 409다")
    void concurrentAdminAction(String type, boolean adminFirst) throws Exception {
        boolean payment = type.equals("입금");
        Runnable action = payment ? this::pay : () -> change(CONFIRMED);
        if (adminFirst) {
            overlap(action, cancelUnpaid, null);
            check(payment ? "REQUESTED" : "CONFIRMED", payment ? "DEPOSIT_PAID" : "UNPAID", 5, 1);
        } else {
            overlap(cancelUnpaid, action, payment ? ReservationErrorCode.PAYMENT_NOT_EDITABLE
                    : ReservationErrorCode.RESERVATION_INVALID_STATUS);
            check("CANCELLED", "UNPAID", 2, 1);
        }
        assertThat(jdbc.queryForObject("select count(*) from payment", Integer.class)).isEqualTo(payment && adminFirst ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource({"직접,true", "직접,false", "행사,true", "행사,false", "자동,true"})
    @DisplayName("직접 취소·행사취소·다른 서버의 해제가 겹쳐도 취소 이력과 좌석 반환은 한 번이다")
    void concurrentCancel(String type, boolean releaseFirst) throws Exception {
        Runnable cancel = switch (type) {
            case "직접" -> () -> change(CANCELLED);
            case "행사" -> () -> departures.cancel(1011,
                    new AdminDepartureCancelRequest(DepartureStatus.OPEN, ReasonType.AGENCY, "2026-12-10"), 9001);
            default -> cancelUnpaid;
        };
        if (releaseFirst) {
            overlap(cancelUnpaid, cancel, type.equals("직접") ? ReservationErrorCode.RESERVATION_INVALID_STATUS : null);
        } else {
            overlap(cancel, cancelUnpaid, null);
        }
        check("CANCELLED", "UNPAID", 2, 1);
        assertThat(jdbc.queryForObject("select changed_by_type from reservation_status_history", String.class))
                .isEqualTo(releaseFirst ? "SYSTEM" : "ADMIN");
    }

    /** 예약 한 건의 상태와 이력 수, 같은 출발건의 점유 인원, 환불이 없는지 확인한다. */
    private void check(String status, String payment, int seats, int histories) {
        assertThat(jdbc.queryForMap("""
                select r.status, r.payment_status, d.reserved_pax from reservation r
                join travel_departure d on r.departure_id = d.id where r.id = 7101
                """)).containsEntry("status", status).containsEntry("payment_status", payment).containsEntry("reserved_pax", seats);
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history where reservation_id = 7101",
                Integer.class)).isEqualTo(histories);
        assertThat(jdbc.queryForObject("select count(*) from refund", Integer.class)).isZero();
    }

    /** 전액 방식 예약에 일부 금액만 등록한다. */
    private long pay() {
        return payments.register(7101, new AdminPaymentRequest.Register(Payment.Type.FULL, BigDecimal.valueOf(10000),
                "시험", OffsetDateTime.parse("2026-12-03T10:00:00+09:00"), UUID.randomUUID()), 9001).id();
    }

    /** 예약 상세에서 접수·입금대기를 보고 확정이나 직접 취소를 누른다. */
    private void change(ReservationStatus status) {
        admin.changeStatus(7101, new AdminReservationStatusRequest(REQUESTED, PaymentStatus.UNPAID, status, "시험"), 9001);
    }

    /** 두 번째 요청이 첫 번째 연결의 잠금을 기다리는 것을 PostgreSQL에서 본 뒤 첫 요청을 커밋한다. */
    private void overlap(Runnable first, Runnable second, ReservationErrorCode expected) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            var pending = tx.execute(status -> {
                first.run();
                var attempt = executor.submit(second);
                org.awaitility.Awaitility.await().pollInSameThread().until(() -> jdbc.queryForObject("""
                        select exists(select 1 from pg_stat_get_backend_idset() as b(id)
                            where pg_backend_pid() = any(pg_blocking_pids(pg_stat_get_backend_pid(b.id))))
                        """, Boolean.class));
                return attempt;
            });
            if (expected == null) {
                pending.get(10, TimeUnit.SECONDS);
            } else {
                assertThatThrownBy(() -> pending.get(10, TimeUnit.SECONDS)).cause()
                        .isInstanceOfSatisfying(BusinessException.class, e -> {
                            assertThat(e.getErrorCode()).isEqualTo(expected);
                            assertThat(e.getErrorCode().status()).isEqualTo(HttpStatus.CONFLICT);
                        });
            }
        }
    }
}
