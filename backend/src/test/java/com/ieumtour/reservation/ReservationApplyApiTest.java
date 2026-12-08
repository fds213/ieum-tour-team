package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

/** 예약 신청 API(C-10, POST /api/reservations). 서비스 규칙은 ReservationApplyServiceTest가 보고, 여기서는 응답 모양만 본다. 시계 2026-12-01 12:00. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = "/product/cleanup.sql", executionPhase = AFTER_TEST_METHOD)
class ReservationApplyApiTest {

    @Autowired
    MockMvc mockMvc;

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
              "agreedTermIds": [1],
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
}
