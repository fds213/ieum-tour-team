package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.repository.DepartureRepository;
import com.ieumtour.reservation.dto.ReservationDepartureCancelResult;
import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.service.ReservationService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/** 신청(C-10) 때 잡은 좌석과 행사취소(A-24)·직접 거절·취소(A-31)·환불(A-35) 때 푸는 좌석이 같은지 확인한다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_CLASS)
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationInfantSeatApiTest {

    /** 출발건 4001(예약 5석)에 성인 1·유아 1, 전액 방식. 유아 가격은 0원이다. */
    private static final String ADULT_AND_INFANT = """
            {
              "departureId": 4001,
              "paymentPlan": "FULL",
              "expectedTotalAmount": 500000,
              "bookerName": "김이음",
              "bookerPhone": "010-1234-5678",
              "bookerEmail": "ieum@example.com",
              "travelers": [
                { "ageType": "ADULT", "name": "김이음", "birthDate": "1985-03-02", "gender": "FEMALE",
                  "phone": "01012345678", "email": "ieum@example.com" },
                { "ageType": "INFANT", "name": "김아기", "birthDate": "2025-06-01", "gender": "MALE",
                  "phone": "01012345678" }
              ],
              "agreedTermIds": [4101, 4102, 4103],
              "cashReceiptRequested": false
            }
            """;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper mapper;

    @Autowired
    DepartureRepository departures;

    @Autowired
    ReservationService reservations;

    @Autowired
    TransactionTemplate transaction;

    /** 출발건을 잠그고 행사취소로 바꾼 트랜잭션에서 예약을 일괄 취소한다. */
    private ReservationDepartureCancelResult cancelDeparture() {
        return transaction.execute(status -> {
            departures.findByIdForUpdate(4001).orElseThrow().changeStatus(DepartureStatus.CANCELLED);
            return reservations.cancelForDeparture(4001, Refund.ReasonType.AGENCY, 9001);
        });
    }

    @ParameterizedTest
    @CsvSource(value = {"false, 1, REFUND", "true, 2, REFUND", "NULL, 2, REFUND",
            "false, 1, DEPARTURE", "true, 2, DEPARTURE",
            "false, 1, REJECTED", "true, 2, REJECTED", "false, 1, CANCELLED", "true, 2, CANCELLED"}, nullValues = "NULL")
    @WithLoginAdmin
    @DisplayName("성인 1·유아 1 신청은 설정에 따라 1석 또는 2석을 잡고 행사취소·직접 거절·취소·환불 뒤 신청 전 값으로 돌아간다")
    void applyAndReturnSeats(String setting, int seats, String action) throws Exception {
        jdbc.update("insert into departure_price (departure_id, age_type, price) values (4001, 'INFANT', 0)");
        if (setting != null) {
            jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', ?)", setting);
        }
        try {
            mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                            .contentType(MediaType.APPLICATION_JSON).content(ADULT_AND_INFANT)))
                    .andExpect(status().isOk());
            assertThat(reservedPax()).isEqualTo(5 + seats);
            assertThat(jdbc.queryForObject("select occupied_seats from reservation", Integer.class)).isEqualTo(seats);

            if (action.equals("DEPARTURE")) {
                assertSeatSettingReadOnly(Boolean.parseBoolean(setting));
                assertThat(cancelDeparture()).isEqualTo(new ReservationDepartureCancelResult(1, 0));
                assertThat(reservedPax()).isEqualTo(5);
                return;
            }

            long reservationId = jdbc.queryForObject("select id from reservation", Long.class);
            if (!action.equals("REFUND")) {
                assertSeatSettingReadOnly(Boolean.parseBoolean(setting));
                mockMvc.perform(withCsrf(mockMvc, patch("/api/admin/reservations/{id}/status", reservationId)
                                .contentType(MediaType.APPLICATION_JSON).content("""
                                        {"fromStatus":"REQUESTED","status":"%s","reason":"담당자 확인"}
                                        """.formatted(action))))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(action));
                assertThat(reservedPax()).isEqualTo(5);
                return;
            }
            // 환불 요청은 받은 돈이 1원 이상이어야 한다
            jdbc.update("""
                    insert into payment (reservation_id, payment_type, method, amount, paid_at)
                    values (?, 'DEPOSIT', 'BANK_TRANSFER', 1000, now())
                    """, reservationId);
            mockMvc.perform(withCsrf(mockMvc, post("/api/admin/reservations/{id}/refunds", reservationId)
                            .contentType(MediaType.APPLICATION_JSON).content("""
                                    {"fromStatus":"REQUESTED","status":"REJECTED","reasonType":"ETC","reason":"담당자 확인",
                                     "expectedPaidTotal":1000,"cancelFee":0}
                                    """)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.reservationStatus").value("REJECTED"));
            assertThat(reservedPax()).isEqualTo(5);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    @ParameterizedTest
    @CsvSource({"false, true, 1, REJECTED", "false, true, 1, CANCELLED", "false, true, 1, REFUND",
            "false, true, 1, DEPARTURE", "true, false, 2, REJECTED", "true, false, 2, CANCELLED",
            "true, false, 2, REFUND", "true, false, 2, DEPARTURE"})
    @WithLoginAdmin
    @DisplayName("성인 1·유아 1 신청 뒤 유아 좌석 설정이 바뀌어도 직접 취소·거절·환불·행사취소는 저장한 좌석 수만 돌려준다")
    void returnsSavedSeatsAfterSettingFlip(String before, String after, int seats, String action) throws Exception {
        jdbc.update("insert into departure_price (departure_id, age_type, price) values (4001, 'INFANT', 0)");
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', ?)", before);
        try {
            mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                            .contentType(MediaType.APPLICATION_JSON).content(ADULT_AND_INFANT)))
                    .andExpect(status().isOk());
            assertThat(reservedPax()).isEqualTo(5 + seats);
            assertThat(jdbc.queryForObject("select occupied_seats from reservation", Integer.class)).isEqualTo(seats);

            jdbc.update("update site_setting set setting_value = ? where setting_key = 'infant_occupies_seat'", after);

            if (action.equals("DEPARTURE")) {
                assertThat(cancelDeparture()).isEqualTo(new ReservationDepartureCancelResult(1, 0));
                assertThat(reservedPax()).isEqualTo(5);
                return;
            }
            long reservationId = jdbc.queryForObject("select id from reservation", Long.class);
            if (!action.equals("REFUND")) {
                mockMvc.perform(withCsrf(mockMvc, patch("/api/admin/reservations/{id}/status", reservationId)
                                .contentType(MediaType.APPLICATION_JSON).content("""
                                        {"fromStatus":"REQUESTED","status":"%s","reason":"담당자 확인"}
                                        """.formatted(action))))
                        .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(action));
                assertThat(reservedPax()).isEqualTo(5);
                return;
            }
            jdbc.update("""
                    insert into payment (reservation_id, payment_type, method, amount, paid_at)
                    values (?, 'DEPOSIT', 'BANK_TRANSFER', 1000, now())
                    """, reservationId);
            mockMvc.perform(withCsrf(mockMvc, post("/api/admin/reservations/{id}/refunds", reservationId)
                            .contentType(MediaType.APPLICATION_JSON).content("""
                                    {"fromStatus":"REQUESTED","status":"CANCELLED","reasonType":"ETC","reason":"담당자 확인",
                                     "expectedPaidTotal":1000,"cancelFee":0}
                                    """)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.reservationStatus").value("CANCELLED"));
            assertThat(reservedPax()).isEqualTo(5);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    /** 신청과 반환 사이에 A-49로 유아 좌석 포함 여부만 뒤집을 수 없어야 한다. */
    private void assertSeatSettingReadOnly(boolean current) throws Exception {
        String url = "/api/admin/site-settings";
        var response = mockMvc.perform(get(url)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.infantOccupiesSeat").value(current)).andReturn().getResponse();
        var body = mapper.readTree(response.getContentAsByteArray()).get("data").asObject()
                .put("companyName", "이음여행").put("infantOccupiesSeat", !current);
        mockMvc.perform(withCsrf(mockMvc, put(url).contentType(MediaType.APPLICATION_JSON).content(body.toString())))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("infantOccupiesSeat"));
    }

    /** 신청한 출발건의 점유 좌석을 읽는다. */
    private int reservedPax() {
        return jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class);
    }
}
