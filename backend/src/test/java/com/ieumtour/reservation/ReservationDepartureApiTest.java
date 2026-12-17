package com.ieumtour.reservation;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Transactional
@Sql("/product/fixtures.sql")
class ReservationDepartureApiTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("출발건 칸과 두 결제 칸을 같은 단계로 반환하고 국내 기준 금액만으로 예약금 방식을 빼지 않는다")
    void returnsFlatDepartureWithDomesticPaymentOptions() throws Exception {
        configureDomesticLimit();

        mvc.perform(get("/api/departures/{id}", 1017))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.departure").doesNotExist())
                .andExpect(jsonPath("$.data.id").value(1017))
                .andExpect(jsonPath("$.data.departureDate").value("2027-01-12"))
                .andExpect(jsonPath("$.data.startTime").value("09:30"))
                .andExpect(jsonPath("$.data.bookingDeadline").value("2027-01-05T18:00:00+09:00"))
                .andExpect(jsonPath("$.data.prices[0].price").value(520000))
                .andExpect(jsonPath("$.data.productId").value(101))
                .andExpect(jsonPath("$.data.regionType").value("DOMESTIC"))
                .andExpect(jsonPath("$.data.paymentPlans").value(contains("FULL", "DEPOSIT")))
                .andExpect(jsonPath("$.data.paymentLimitAmount").value(600000))
                .andExpect(jsonPath("$.data.singleRoomOption").value(nullValue()));
    }

    @Test
    @DisplayName("같은 날 낮에 첫 입금이 마감되면 나눠 낼 수 있고 잔금보다 늦어지면 전액만 받는다")
    void changesPaymentPlansWhenConfiguredDeadlinesCoincide() throws Exception {
        jdbc.update("update travel_product set balance_due_days = 7 where id = 101");
        jdbc.update("insert into site_setting (setting_key, setting_value) values (?, ?)", "unpaid_release_days", "0");

        mvc.perform(get("/api/departures/{id}", 1011))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentPlans").value(contains("FULL", "DEPOSIT")));

        jdbc.update("update site_setting set setting_value = ? where setting_key = ?", "2", "unpaid_release_days");
        mvc.perform(get("/api/departures/{id}", 1011))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentPlans").value(contains("FULL", "DEPOSIT")));

        jdbc.update("update site_setting set setting_value = ? where setting_key = ?", "3", "unpaid_release_days");
        mvc.perform(get("/api/departures/{id}", 1011))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentPlans").value(contains("FULL")))
                .andExpect(jsonPath("$.data.paymentLimitAmount").value(nullValue()));
    }

    @Test
    @DisplayName("국내 기준 금액이 설정돼도 해외 출발건에는 null을 반환한다")
    void returnsNullLimitForOverseasDeparture() throws Exception {
        configureDomesticLimit();

        mvc.perform(get("/api/departures/{id}", 1061))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.regionType").value("OVERSEAS"))
                .andExpect(jsonPath("$.data.paymentLimitAmount").value(nullValue()));
    }

    @Test
    @DisplayName("최대 인원이 비어 있으면 예약 가능하고 남은 좌석은 null이다")
    void returnsNullRemainingPaxForUnlimitedDeparture() throws Exception {
        jdbc.update("update travel_departure set max_pax = null where id = 1011");

        mvc.perform(get("/api/departures/{id}", 1011))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.remainingPax").value(nullValue()))
                .andExpect(jsonPath("$.data.bookable").value(true));
    }

    @ParameterizedTest
    @CsvSource({"1013, 20", "1014, 0"})
    @DisplayName("공개 마감과 만석 출발건은 조회되며 예약 불가로 반환한다")
    void returnsBookableFalseForClosedOrFullDepartures(long id, int remainingPax) throws Exception {
        mvc.perform(get("/api/departures/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bookable").value(false))
                .andExpect(jsonPath("$.data.remainingPax").value(remainingPax));
    }

    @ParameterizedTest
    @ValueSource(longs = {1018, 1016, 1051, 9999})
    @DisplayName("준비중·지난 출발건·미공개 상품·없는 출발건은 404다")
    void rejectsUnavailableDeparture(long id) throws Exception {
        assertDepartureNotFound(id);
    }

    @Test
    @DisplayName("숨긴 상품의 출발건은 404다")
    void rejectsHiddenProduct() throws Exception {
        jdbc.update("update travel_product set visible = false where id = 101");

        assertDepartureNotFound(1011);
    }

    /** 테스트용 국내 전액 결제 기준 금액을 설정한다. */
    private void configureDomesticLimit() {
        jdbc.update("insert into site_setting (setting_key, setting_value) values (?, ?)",
                "domestic_full_payment_limit_amount", "600000");
    }

    /** 보이지 않는 출발건의 공통 응답을 확인한다. */
    private void assertDepartureNotFound(long id) throws Exception {
        mvc.perform(get("/api/departures/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }
}
