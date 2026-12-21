package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.dto.ReservationCreateRequest;
import com.ieumtour.reservation.dto.ReservationCreateRequest.TravelerInput;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.reservation.service.ReservationApplyService;
import com.ieumtour.reservation.service.ReservationApplyService.Applied;
import com.ieumtour.support.TestcontainersConfig;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** 예약 신청의 자정 경계(잠금 뒤 단일 접수 시각)와 UTC JVM 생년월일 한국 날짜 검증을 확인한다(#396). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, ReservationApplyBoundaryTest.ControllableClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"},
        statements = "delete from member where id = 77003", executionPhase = AFTER_TEST_METHOD)
class ReservationApplyBoundaryTest {

    private static final Instant BEFORE_MIDNIGHT_KST = Instant.parse("2026-12-01T14:59:59Z"); // 2026-12-01 23:59:59+09:00
    private static final Instant AFTER_MIDNIGHT_KST = Instant.parse("2026-12-01T15:00:01Z");  // 2026-12-02 00:00:01+09:00

    @Autowired
    ReservationApplyService applyService;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    DataSource dataSource;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MutableClock clock;

    @MockitoSpyBean
    ReservationRepository reservationRepository;

    @AfterEach
    void resetSpy() {
        reset(reservationRepository);
    }

    @ParameterizedTest
    @CsvSource({"DISABLED", "RESET", "EXPIRED"})
    @DisplayName("출발건 잠금 대기 중 사용 중지·비밀번호 재설정·12시간 만료 시 세션을 끝내고 좌석을 되돌린다")
    void invalidWhileWaiting(String reason) throws Exception {
        clock.set(BEFORE_MIDNIGHT_KST);
        jdbc.update("insert into member (id, name, phone) values (77003, '회원 셋', '01000000000')");
        var session = new MockHttpSession();
        var form = withCsrf(mockMvc, post("/api/reservations").session(session)
                .with(MemberReservationApiTest.member(77003, clock.instant().minusSeconds(43199)))
                .contentType(MediaType.APPLICATION_JSON).content(apiRequest("1985-03-02")));
        try (var executor = Executors.newSingleThreadExecutor(); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 4001 for update");
            var task = executor.submit(() -> mockMvc.perform(form));
            waitUntilRowLockQueued();
            switch (reason) {
                case "DISABLED" -> jdbc.update("update member set status = 'DISABLED' where id = 77003");
                case "RESET" -> jdbc.update("update member set session_version = session_version + 1 where id = 77003");
                case "EXPIRED" -> clock.set(AFTER_MIDNIGHT_KST);
            }
            holder.rollback();
            task.get(10, TimeUnit.SECONDS).andExpect(status().isUnauthorized());
            assertThat(session.isInvalid()).isTrue();
            assertNothingSaved();
        }
    }

    @Test
    @DisplayName("자정 직전에 신청을 시작해 잠금을 기다리다 자정을 넘기면 예약번호·첫 입금 기한·requestedAt이 모두 잠금 뒤 날짜로 통일된다")
    void unifiesTimestampAfterDepartureLockAcrossMidnight() throws Exception {
        clock.set(BEFORE_MIDNIGHT_KST);

        Applied applied;
        try (var executor = Executors.newSingleThreadExecutor(); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 4001 for update");

            Future<Applied> task = executor.submit(() -> applyService.apply(depositRequest()));
            waitUntilRowLockQueued();
            assertThat(task.isDone()).isFalse();

            clock.set(AFTER_MIDNIGHT_KST);
            holder.rollback();
            applied = task.get(10, TimeUnit.SECONDS);
        }

        assertThat(applied.reservationNo()).matches("IE-261202-[2-9A-HJ-NP-Z]{6}");
        Map<String, Object> row = jdbc.queryForMap("""
                select deposit_due_at, requested_at from reservation where id = ?
                """, applied.reservationId());
        assertThat(toKorea(row.get("deposit_due_at"))).isEqualTo("2026-12-04T00:00:01+09:00");
        assertThat(toKorea(row.get("requested_at"))).isEqualTo("2026-12-02T00:00:01+09:00");
        Instant historyCreatedAt = ((Timestamp) jdbc.queryForObject(
                "select created_at from reservation_status_history where reservation_id = ?",
                Object.class, applied.reservationId())).toInstant();
        assertThat(historyCreatedAt).isEqualTo(AFTER_MIDNIGHT_KST);
    }

    @Test
    @DisplayName("자정 1나노초 전 신청도 저장할 때 다음 날로 넘어가지 않고 초 단위로 48시간을 준다")
    void keepsRequestAndDeadlineInTheSameSecond() {
        clock.set(BEFORE_MIDNIGHT_KST.plusNanos(999_999_999));
        Applied applied = applyService.apply(depositRequest());
        Map<String, Object> row = jdbc.queryForMap(
                "select requested_at, deposit_due_at from reservation where id = ?", applied.reservationId());
        assertThat(toKorea(row.get("requested_at"))).isEqualTo("2026-12-01T23:59:59.999999+09:00");
        assertThat(toKorea(row.get("deposit_due_at"))).isEqualTo("2026-12-03T23:59:59+09:00");
    }

    @Test
    @DisplayName("자정 직전에는 예약금 결제가 가능했지만 잠금 뒤 자정을 넘겨 잔금 기한과 겹치면 paymentPlan 오류로 거절한다")
    void checksPaymentPlanWithPostLockDateAcrossMidnight() throws Exception {
        // 잔금은 12-03 23:59:59까지다. 잠금 직전 첫 입금 기한은 1초 이르고 잠금을 얻은 뒤에는 2초 늦다.
        jdbc.update("update travel_product set balance_due_days = 3 where id = 401");
        jdbc.update("update travel_departure set departure_date = '2026-12-06', return_date = '2026-12-08' where id = 4001");
        clock.set(BEFORE_MIDNIGHT_KST.minusSeconds(1));

        try (var executor = Executors.newSingleThreadExecutor(); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 4001 for update");

            Future<Applied> task = executor.submit(() -> applyService.apply(depositRequest()));
            waitUntilRowLockQueued();
            assertThat(task.isDone()).isFalse();

            clock.set(AFTER_MIDNIGHT_KST);
            holder.rollback();

            assertThatThrownBy(() -> task.get(10, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause()
                    .isInstanceOfSatisfying(BusinessException.class, e -> {
                        assertThat(e.getErrorCode()).isEqualTo(CommonErrorCode.INVALID_INPUT);
                        assertThat(e.getFieldErrors()).extracting(f -> f.field()).containsExactly("paymentPlan");
                    });
        }

        assertThat(jdbc.queryForObject("select count(*) from reservation", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(5);
    }

    @Test
    @DisplayName("UTC JVM에서 한국 시각 자정 직후 API 신청은 한국 기준 어제 생년월일은 통과하고 오늘·미래는 거절한다")
    void validatesBirthDateByKoreaDateOnUtcJvm() throws Exception {
        // 한국 시각 2026-12-15 01:00 = UTC 2026-12-14 16:00
        clock.set(Instant.parse("2026-12-14T16:00:00Z"));
        TimeZone original = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

            mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                            .contentType(MediaType.APPLICATION_JSON).content(apiRequest("2026-12-14"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.reservationNo").isNotEmpty());

            mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                            .contentType(MediaType.APPLICATION_JSON).content(apiRequest("2026-12-15"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value("travelers[0].birthDate"));

            mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                            .contentType(MediaType.APPLICATION_JSON).content(apiRequest("2026-12-16"))))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value("travelers[0].birthDate"));
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-01T12:00:01+09:00",
            "2026-12-01T12:00:02+09:00"
    })
    @DisplayName("좌석을 잡은 뒤 상품을 다시 읽기 전에 마감일시에 도달하거나 넘으면 409 DEPARTURE_NOT_BOOKABLE이고 예약과 좌석을 되돌린다")
    void rejectsWhenBookingDeadlinePassesAfterOccupySeats(String clockAtRefresh) throws Exception {
        jdbc.update("""
                update travel_departure set booking_deadline = '2026-12-01T12:00:01+09:00' where id = 4001
                """);
        clock.set(OffsetDateTime.parse("2026-12-01T12:00:00+09:00").toInstant());
        Instant nextInstant = OffsetDateTime.parse(clockAtRefresh).toInstant();
        doAnswer(invocation -> {
            clock.set(nextInstant);
            return invocation.callRealMethod();
        }).when(reservationRepository).refreshProduct(any());

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(apiRequest("1985-03-02"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_BOOKABLE"));

        assertNothingSaved();
    }

    @Test
    @DisplayName("마감일시가 비어 있을 때 좌석을 잡은 뒤 출발일 0시를 넘기면 409 DEPARTURE_NOT_BOOKABLE이고 예약과 좌석을 되돌린다")
    void rejectsWhenDepartureDayStartsAfterOccupySeatsWithoutDeadline() throws Exception {
        jdbc.update("""
                update travel_departure
                set departure_date = '2026-12-02', return_date = '2026-12-04', booking_deadline = null
                where id = 4001
                """);
        clock.set(OffsetDateTime.parse("2026-12-01T23:59:59+09:00").toInstant());
        doAnswer(invocation -> {
            clock.set(OffsetDateTime.parse("2026-12-02T00:00:00+09:00").toInstant());
            return invocation.callRealMethod();
        }).when(reservationRepository).refreshProduct(any());

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(apiRequest("1985-03-02"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_BOOKABLE"));

        assertNothingSaved();
    }

    @ParameterizedTest
    @CsvSource({"150000", "200000"})
    @DisplayName("좌석을 잡은 뒤 마감 시각이 지나고 예약금이 바뀌어도 가격 변경이 아니라 409 DEPARTURE_NOT_BOOKABLE로 거절한다")
    void rejectsExpiredDepartureBeforeDepositPriceCheck(long updatedDepositAmount) throws Exception {
        jdbc.update("""
                update travel_departure set booking_deadline = '2026-12-01T12:00:01+09:00' where id = 4001
                """);
        clock.set(OffsetDateTime.parse("2026-12-01T12:00:00+09:00").toInstant());
        doAnswer(invocation -> {
            clock.set(OffsetDateTime.parse("2026-12-01T12:00:02+09:00").toInstant());
            try (Connection separate = dataSource.getConnection();
                    PreparedStatement ps = separate.prepareStatement(
                            "update travel_product set deposit_amount = ? where id = 401")) {
                ps.setLong(1, updatedDepositAmount);
                ps.executeUpdate();
            }
            return invocation.callRealMethod();
        }).when(reservationRepository).refreshProduct(any());

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(depositApiRequest(150_000L))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_BOOKABLE"));

        assertNothingSaved();
    }

    @Test
    @DisplayName("마감일시 1초 전에 좌석을 잡고 상품 재확인 뒤에도 마감 전이면 정상 접수된다")
    void acceptsOneSecondBeforeBookingDeadline() throws Exception {
        jdbc.update("""
                update travel_departure set booking_deadline = '2026-12-01T12:00:01+09:00' where id = 4001
                """);
        clock.set(OffsetDateTime.parse("2026-12-01T12:00:00+09:00").toInstant());

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(apiRequest("1985-03-02"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationNo").isNotEmpty());

        assertThat(jdbc.queryForObject("select count(*) from reservation where departure_id = 4001", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(6);
        Instant savedRequestedAt = ((Timestamp) jdbc.queryForObject(
                "select requested_at from reservation where departure_id = 4001", Object.class)).toInstant();
        assertThat(savedRequestedAt).isEqualTo(OffsetDateTime.parse("2026-12-01T12:00:00+09:00").toInstant());
    }

    /** 예약·여행자·이력이 남지 않고 출발건의 좌석 수가 처음(5) 그대로인지 확인한다. */
    private void assertNothingSaved() {
        assertThat(jdbc.queryForObject("select count(*) from reservation where departure_id = 4001", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from reservation_traveler", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(5);
    }

    /** 지정한 예상 예약금으로 예약금 방식 신청 JSON을 만든다. */
    private static String depositApiRequest(long expectedDepositAmount) {
        return """
                {
                  "departureId": 4001,
                  "paymentPlan": "DEPOSIT",
                  "expectedTotalAmount": 500000,
                  "expectedDepositAmount": %d,
                  "bookerName": "김이음",
                  "bookerPhone": "010-1234-5678",
                  "bookerEmail": "ieum@example.com",
                  "travelers": [
                    { "ageType": "ADULT", "name": "김이음", "birthDate": "1985-03-02", "gender": "FEMALE",
                      "phone": "01012345678", "email": "ieum@example.com" }
                  ],
                  "agreedTermIds": [4101, 4102, 4103],
                  "cashReceiptRequested": false
                }
                """.formatted(expectedDepositAmount);
    }

    /** pg_stat_activity에서 출발건 행 잠금을 기다리기 시작할 때까지 짧게 확인한다. */
    private void waitUntilRowLockQueued() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity
                    where datname = current_database() and wait_event_type = 'Lock'
                    """, Integer.class);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("출발건 잠금 대기가 시작되지 않았습니다.");
    }

    /** 출발건 4001에 성인 1명 예약금 방식 신청. */
    private static ReservationCreateRequest depositRequest() {
        return new ReservationCreateRequest(
                4001L, PaymentPlan.DEPOSIT, null, BigDecimal.valueOf(500_000L), BigDecimal.valueOf(100_000L),
                "김이음", "01012345678", "ieum@example.com",
                List.of(new TravelerInput(AgeType.ADULT, "김이음", LocalDate.of(1985, 3, 2),
                        Gender.FEMALE, "01012345678", "ieum@example.com")),
                null, List.of(4101L, 4102L, 4103L), false, null);
    }

    /** 지정한 여행자 생년월일로 신청 JSON을 만든다. */
    private static String apiRequest(String birthDate) {
        return """
                {
                  "departureId": 4001,
                  "paymentPlan": "FULL",
                  "expectedTotalAmount": 500000,
                  "bookerName": "김이음",
                  "bookerPhone": "010-1234-5678",
                  "bookerEmail": "ieum@example.com",
                  "travelers": [
                    { "ageType": "ADULT", "name": "김이음", "birthDate": "%s", "gender": "FEMALE",
                      "phone": "01012345678", "email": "ieum@example.com" }
                  ],
                  "agreedTermIds": [4101, 4102, 4103],
                  "cashReceiptRequested": false
                }
                """.formatted(birthDate);
    }

    /** DB의 timestamptz를 한국 시각 문자열로 바꾼다. */
    private static String toKorea(Object value) {
        OffsetDateTime time = ((Timestamp) value).toInstant().atOffset(ZoneOffset.ofHours(9));
        return time.toString();
    }

    /** 시험 도중 시각을 앞으로 옮길 수 있는 한국 시간대 시계. */
    static final class MutableClock extends Clock {

        private final AtomicReference<Instant> current;
        private final ZoneId zone;

        private MutableClock(Instant initial, ZoneId zone) {
            this.current = new AtomicReference<>(initial);
            this.zone = zone;
        }

        /** 시계가 가리키는 순간을 바꾼다. */
        void set(Instant next) {
            current.set(next);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(current.get(), zone);
        }

        @Override
        public Instant instant() {
            return current.get();
        }
    }

    /** 시험용 가변 시계 빈을 등록한다. */
    @TestConfiguration(proxyBeanMethods = false)
    static class ControllableClockConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(BEFORE_MIDNIGHT_KST, KoreaTime.ZONE);
        }
    }
}
