package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

/** 예약 신청 API(C-10, POST /api/reservations)의 응답과 필수 약관 누락 시 롤백을 확인한다. 시계 2026-12-01 12:00. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationApplyApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    JsonMapper mapper;

    /** 출발건 4001에 성인 1명, 전액 방식. */
    static final String VALID = """
            {
              "departureId": 4001,
              "paymentPlan": "FULL",
              "expectedTotalAmount": 500000,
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
            """;

    @Test
    @DisplayName("신청하면 순번 id 없이 예약번호와 조회 토큰·만료 시각(+09:00)을 돌려준다")
    void returnsReservationNoAndToken() throws Exception {
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.reservationNo").value(org.hamcrest.Matchers.matchesPattern("IE-261201-[2-9A-HJ-NP-Z]{6}")))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.accessExpiresAt").value(org.hamcrest.Matchers.endsWith("+09:00")))
                .andExpect(jsonPath("$.data.id").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithLoginAdmin
    @Sql({"/member/fixtures.sql", "/reservation/apply-fixtures.sql"})
    @Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
            executionPhase = AFTER_TEST_METHOD)
    @DisplayName("현금영수증 신청 여부는 보낸 참·거짓 그대로 저장되고 관리자 상세에 표시된다")
    void storesCashReceiptChoice(boolean requested) throws Exception {
        String request = VALID.replace("\"cashReceiptRequested\": false", "\"cashReceiptRequested\":" + requested);
        assertThat(request).isNotEqualTo(VALID);
        var response = mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cashReceiptRequested").doesNotExist())
                .andReturn().getResponse();
        String reservationNo = mapper.readTree(response.getContentAsByteArray())
                .path("data").path("reservationNo").asString();

        assertThat(jdbc.queryForObject("select cash_receipt_requested from reservation where reservation_no = ?",
                Boolean.class, reservationNo)).isEqualTo(requested);
        Long reservationId = jdbc.queryForObject("select id from reservation where reservation_no = ?",
                Long.class, reservationNo);
        mockMvc.perform(get("/api/admin/reservations/{id}", reservationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cashReceiptRequested").value(requested));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ", \"cashReceiptRequested\": null"})
    @DisplayName("현금영수증 신청 여부가 누락되거나 null이면 해당 칸 오류를 반환한다")
    void requiresCashReceiptChoice(String field) throws Exception {
        String request = VALID.replace(",\n  \"cashReceiptRequested\": false", field);
        assertThat(request).isNotEqualTo(VALID);
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("cashReceiptRequested"));
        assertNoReservationOrSeatChange();
    }

    @ParameterizedTest
    @CsvSource({
            ", 2027-01-10, 2026-12-03",
            "0, 2027-01-10, 2026-12-01",
            "7, 2027-01-10, 2026-12-08",
            "30, 2027-01-10, 2026-12-31",
            "7, 2026-12-03, 2026-12-02",
            "7, 2026-12-01, 2026-12-01"
    })
    @DisplayName("첫 입금 기한을 설정 일수와 출발일에 맞춰 한국 시간 23:59:59로 저장한다")
    void storesDepositDueAt(Integer releaseDays, LocalDate departureDate, LocalDate expectedDate) throws Exception {
        if (releaseDays != null) {
            jdbc.update("insert into site_setting (setting_key, setting_value) values (?, ?)",
                    "unpaid_release_days", releaseDays.toString());
        }
        jdbc.update("""
                update travel_departure
                set departure_date = ?, return_date = ?, booking_deadline = '2026-12-01 18:00:00+09'
                where id = 4001
                """, departureDate, departureDate.plusDays(2));

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isOk());

        OffsetDateTime depositDueAt = jdbc.queryForObject(
                "select deposit_due_at from reservation where departure_id = 4001", OffsetDateTime.class);
        assertThat(depositDueAt).isEqualTo(OffsetDateTime.parse(expectedDate + "T23:59:59+09:00"));
    }

    @Test
    @DisplayName("화면이 본 총액이 다르면 409 RESERVATION_PRICE_CHANGED다")
    void priceChanged() throws Exception {
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID.replace("500000", "499999"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_PRICE_CHANGED"));
    }

    @Test
    @DisplayName("아동만 신청하면 travelers 칸 오류를 반환하고 예약과 좌석을 남기지 않는다")
    void rejectsChildOnlyReservation() throws Exception {
        String request = VALID.replace("\"ADULT\"", "\"CHILD\"").replace("500000", "450000");
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("travelers"))
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value("성인이 1명 이상 있어야 합니다."));

        assertNoReservationOrSeatChange();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", ", \"email\": \"\""})
    @DisplayName("여행자 이메일을 생략하거나 빈 문자열로 보내면 신청되고 이메일은 NULL로 저장된다")
    void appliesWithoutTravelerEmail(String emailField) throws Exception {
        String request = VALID.replace(", \"email\": \"ieum@example.com\"", emailField);
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationNo").isNotEmpty());

        assertThat(jdbc.queryForList("select email from reservation_traveler", String.class))
                .containsExactly((String) null);
    }

    @ParameterizedTest
    @CsvSource({"20, OPEN", "5, CLOSED"})
    @DisplayName("숨긴 상품의 출발건은 만석이거나 마감이어도 404 DEPARTURE_NOT_FOUND다")
    void rejectsHiddenProductBeforeSeatCheck(int reservedPax, String departureStatus) throws Exception {
        jdbc.update("update travel_departure set reserved_pax = ?, status = ? where id = 4003",
                reservedPax, departureStatus);
        String request = VALID.replace("\"departureId\": 4001", "\"departureId\": 4003");
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @Test
    @DisplayName("존재하지 않는 출발건은 404 DEPARTURE_NOT_FOUND다")
    void rejectsUnknownDeparture() throws Exception {
        String request = VALID.replace("\"departureId\": 4001", "\"departureId\": 9999");
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @ParameterizedTest
    @CsvSource({
            "READY, 2026-12-20",
            "CANCELLED, 2026-12-20",
            "DEPARTED, 2026-12-20",
            "OPEN, 2026-11-30"
    })
    @DisplayName("고객에게 보이지 않거나 출발일이 한국 날짜 기준 오늘보다 앞이면 404다")
    void rejectsHiddenOrPastDeparture(String departureStatus, LocalDate departureDate) throws Exception {
        jdbc.update("""
                update travel_departure set status = ?, departure_date = ?,
                       booking_deadline = '2026-12-02T00:00:00+09:00' where id = 4001
                """, departureStatus, departureDate);

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @ParameterizedTest
    @CsvSource({
            "CLOSED, 2026-12-20, 2026-12-02T00:00:00+09:00",
            "OPEN, 2026-12-20, 2026-12-01T11:59:59+09:00",
            "OPEN, 2026-12-01, 2026-12-01T11:59:59+09:00",
            "OPEN, 2026-12-01,"
    })
    @DisplayName("공개 출발건이 마감됐거나 당일인데 마감일시가 비어 있으면 409를 반환한다")
    void keepsClosedOrExpiredDepartureConflict(String departureStatus, LocalDate departureDate,
                                                OffsetDateTime bookingDeadline) throws Exception {
        jdbc.update("update travel_departure set status = ?, departure_date = ?, booking_deadline = ? where id = 4001",
                departureStatus, departureDate, bookingDeadline);

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_BOOKABLE"));
    }

    @Test
    @DisplayName("당일 출발건도 마감일시가 남아 있으면 예약 신청을 받는다")
    void appliesOnDepartureDayBeforeDeadline() throws Exception {
        jdbc.update("""
                update travel_departure set departure_date = '2026-12-01',
                       booking_deadline = '2026-12-01T18:00:00+09:00' where id = 4001
                """);

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationNo").isNotEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "[4101, 4102]"})
    @DisplayName("필수 약관 동의가 빠지면 agreedTermIds 칸 오류를 반환하고 예약과 좌석을 되돌린다")
    void rejectsMissingRequiredTerms(String agreedTermIds) throws Exception {
        String request = VALID.replace("[4101, 4102, 4103]", agreedTermIds);
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("agreedTermIds"));

        assertNoReservationOrSeatChange();
    }

    @ParameterizedTest
    @ValueSource(strings = {"500000.9", "-0.9"})
    @DisplayName("expectedTotalAmount에 소수 JSON 숫자를 보내면 400 INVALID_INPUT과 필드 오류를 반환한다")
    void rejectsDecimalExpectedTotalAmount(String amount) throws Exception {
        String request = VALID.replace("\"expectedTotalAmount\": 500000", "\"expectedTotalAmount\": " + amount);
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("expectedTotalAmount"));

        assertNoReservationOrSeatChange();
    }

    @ParameterizedTest
    @ValueSource(strings = {"100000.9", "-0.9"})
    @DisplayName("expectedDepositAmount에 소수 JSON 숫자를 보내면 400 INVALID_INPUT과 필드 오류를 반환한다")
    void rejectsDecimalExpectedDepositAmount(String amount) throws Exception {
        String request = VALID.replace("\"paymentPlan\": \"FULL\"", "\"paymentPlan\": \"DEPOSIT\"")
                .replace("\"expectedTotalAmount\": 500000,",
                        "\"expectedTotalAmount\": 500000,\n  \"expectedDepositAmount\": " + amount + ",");
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("expectedDepositAmount"));

        assertNoReservationOrSeatChange();
    }

    @ParameterizedTest
    @CsvSource({"0, 200", "4, 200", "5, 400", "7, 400"})
    @DisplayName("금액이 맞아도 첫 입금 기한이 잔금 기한과 같거나 늦으면 예약금 방식을 거절한다")
    void checksDepositPlanAgainstConfiguredDeadline(String releaseDays, int expectedStatus) throws Exception {
        jdbc.update("insert into site_setting (setting_key, setting_value) values (?, ?)",
                "unpaid_release_days", releaseDays);
        String request = VALID.replace("\"paymentPlan\": \"FULL\"", "\"paymentPlan\": \"DEPOSIT\"")
                .replace("\"expectedTotalAmount\": 500000,",
                        "\"expectedTotalAmount\": 500000,\n  \"expectedDepositAmount\": 100000,");
        var result = mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(request)))
                .andExpect(status().is(expectedStatus));
        if (expectedStatus == 200) {
            result.andExpect(jsonPath("$.data.reservationNo").isNotEmpty());
        } else {
            result.andExpect(jsonPath("$.error.fieldErrors[0].field").value("paymentPlan"));
            assertNoReservationOrSeatChange();
        }
    }

    @ParameterizedTest
    @CsvSource({
            "STOPPED, true",
            "ON_SALE, false"
    })
    @DisplayName("출발건 잠금을 기다리는 사이 상품이 판매중지되거나 숨겨지고 출발건이 다시 열리면 404이고 좌석·예약이 그대로다")
    void rejectsWhenProductBecomesUnavailableWhileWaitingForDepartureLock(String nextStatus, boolean nextVisible)
            throws Exception {
        jdbc.update("update travel_departure set status = 'CLOSED' where id = 4001");
        Cookie csrf = csrfCookie(mockMvc);

        MockHttpServletResponse response;
        try (var executor = Executors.newSingleThreadExecutor(); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 4001 for update");

            Future<MockHttpServletResponse> task = executor.submit(() -> performApply(VALID, csrf));
            waitForLockWaiters(1);
            assertThat(task.isDone()).isFalse();

            // 신청이 상품 행을 잠그지 않으므로 별도 커넥션의 상품 수정이 막히지 않고 바로 커밋된다.
            jdbc.update("update travel_product set status = ?, visible = ? where id = 401", nextStatus, nextVisible);

            holder.createStatement().execute("update travel_departure set status = 'OPEN' where id = 4001");
            holder.commit();
            response = task.get(20, TimeUnit.SECONDS);
        }

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(mapper.readTree(response.getContentAsByteArray()).path("error").path("code").asString())
                .isEqualTo("DEPARTURE_NOT_FOUND");
        assertNoReservationOrSeatChange();
    }

    @Test
    @DisplayName("출발건 잠금을 기다리는 사이 상품의 예약금 규칙이 바뀌면 잠금 뒤 다시 읽은 값으로 409 가격 변경을 반환한다")
    void rejectsWhenDepositRuleChangesWhileWaitingForDepartureLock() throws Exception {
        String depositRequest = VALID.replace("\"paymentPlan\": \"FULL\"", "\"paymentPlan\": \"DEPOSIT\"")
                .replace("\"expectedTotalAmount\": 500000,",
                        "\"expectedTotalAmount\": 500000,\n  \"expectedDepositAmount\": 100000,");
        Cookie csrf = csrfCookie(mockMvc);

        MockHttpServletResponse response;
        try (var executor = Executors.newSingleThreadExecutor(); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 4001 for update");

            Future<MockHttpServletResponse> task = executor.submit(() -> performApply(depositRequest, csrf));
            waitForLockWaiters(1);
            assertThat(task.isDone()).isFalse();

            // 총액(50만)보다 작게 올려 항목 2(전액만 가능 400 가림)와 섞이지 않게 예약금 변경만 검증한다.
            jdbc.update("update travel_product set deposit_amount = 150000 where id = 401");

            holder.rollback();
            response = task.get(20, TimeUnit.SECONDS);
        }

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(mapper.readTree(response.getContentAsByteArray()).path("error").path("code").asString())
                .isEqualTo("RESERVATION_PRICE_CHANGED");
        assertNoReservationOrSeatChange();
    }

    @Test
    @DisplayName("마지막 1석이 남았을 때 두 고객이 동시에 신청 POST를 보내면 한 건만 성공하고 다른 한 건은 409로 거절된다")
    void concurrentLastSeatAllowsOnlyOne() throws Exception {
        jdbc.update("update travel_departure set reserved_pax = 19 where id = 4001");
        Cookie firstCsrf = csrfCookie(mockMvc);
        Cookie secondCsrf = csrfCookie(mockMvc);

        List<MockHttpServletResponse> responses;
        try (var executor = Executors.newFixedThreadPool(2); Connection holder = dataSource.getConnection()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 4001 for update");

            Future<MockHttpServletResponse> first = executor.submit(() -> performApply(VALID, firstCsrf));
            Future<MockHttpServletResponse> second = executor.submit(() -> performApply(VALID, secondCsrf));
            waitForLockWaiters(2);

            holder.rollback();
            responses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsExactlyInAnyOrder(200, 409);
        MockHttpServletResponse conflict = responses.stream()
                .filter(response -> response.getStatus() == 409)
                .findFirst().orElseThrow();
        String errorCode = mapper.readTree(conflict.getContentAsByteArray()).path("error").path("code").asString();
        assertThat(errorCode).isEqualTo("DEPARTURE_NOT_BOOKABLE");
        assertThat(jdbc.queryForObject("select count(*) from reservation where departure_id = 4001", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from reservation_traveler", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(20);
    }

    /** 지정한 본문과 CSRF 쿠키로 예약 신청 POST를 보낸다. */
    private MockHttpServletResponse performApply(String body, Cookie csrf) throws Exception {
        return mockMvc.perform(withCsrf(post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(body), csrf))
                .andReturn().getResponse();
    }

    /** pg_stat_activity에서 출발건 행 잠금을 기다리는 세션 수가 채워질 때까지 확인한다. */
    private void waitForLockWaiters(int expectedCount) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbc.queryForObject("""
                    select count(*) from pg_stat_activity
                    where datname = current_database() and wait_event_type = 'Lock'
                    """, Integer.class);
            if (waiting != null && waiting >= expectedCount) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("출발건 행 잠금 대기 세션이 " + expectedCount + "개에 도달하지 않았습니다.");
    }

    /** 예약·여행자가 남지 않고 출발건의 좌석 수가 그대로인지 확인한다. */
    private void assertNoReservationOrSeatChange() {
        assertThat(jdbc.queryForObject("select count(*) from reservation where departure_id = 4001", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from reservation_traveler", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(5);
    }
}
