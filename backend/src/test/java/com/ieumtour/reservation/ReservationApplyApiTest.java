package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.time.LocalDate;
import java.time.OffsetDateTime;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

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

    /** 예약·여행자가 남지 않고 출발건의 좌석 수가 그대로인지 확인한다. */
    private void assertNoReservationOrSeatChange() {
        assertThat(jdbc.queryForObject("select count(*) from reservation where departure_id = 4001", Integer.class))
                .isZero();
        assertThat(jdbc.queryForObject("select count(*) from reservation_traveler", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(5);
    }
}
