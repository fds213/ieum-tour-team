package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.when;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.ReservationApplyApiTest;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = {"CARD_PAYMENT_ENABLED=true", "TOSS_TEST_CLIENT_KEY=test_ck_fake",
        "ieum.card-payment.check-enabled=false",
        "TOSS_TEST_SECRET_KEY=test_sk_fake"})
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql("/reservation/apply-fixtures.sql")
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationCardApplicationTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper mapper;
    @MockitoSpyBean ReservationPaymentMethods methods;
    @MockitoSpyBean CardPaymentGateway gateway;

    @ParameterizedTest(name = "{index}번째 설정")
    @CsvSource({"false,test_ck_fake,test_sk_fake,true", "true,'',test_sk_fake,true",
            "true,test_ck_fake,'',true", "true,test_ck_fake,test_sk_fake:,true",
            "true,wrong,test_sk_fake,true", "true,test_ck_fake,test_sk_fake,false"})
    @DisplayName("꺼짐·키 누락·형식 오류·통신 차단은 무통장만 안내하고 좌석을 잡지 않는다")
    void disabled(String flag, String client, String secret, boolean available) throws Exception {
        when(gateway.isAvailable()).thenReturn(available);
        var configured = new ReservationPaymentMethods(new MockEnvironment()
                .withProperty("CARD_PAYMENT_ENABLED", flag)
                .withProperty("TOSS_TEST_CLIENT_KEY", client)
                .withProperty("TOSS_TEST_SECRET_KEY", secret), gateway);
        when(methods.offered()).thenAnswer(call -> configured.offered());
        for (boolean receipt : new boolean[]{false, true}) {
            apply("FULL", 500000, 100000, receipt).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                    .andExpect(jsonPath("$.error.fieldErrors[0].field").value("paymentMethod"));
            assertUnchanged();
        }
        mvc.perform(get("/api/departures/4001")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentMethods").value(contains("BANK_TRANSFER")));
    }

    /** 신청을 거절하면 예약과 좌석 점유가 남지 않는다. */
    private void assertUnchanged() {
        assertThat(jdbc.queryForObject("select count(*) from reservation", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class)).isEqualTo(5);
    }

    /** 설정으로 카드 신청을 열어 상세를 확인할 예약을 만든다. */
    private JsonNode accepted(String plan, long total) throws Exception {
        var result = apply(plan, total, 100, false).andExpect(status().isOk()).andReturn();
        return mapper.readTree(result.getResponse().getContentAsByteArray()).get("data");
    }

    /** 신청 직후 받은 토큰으로 같은 예약의 상세를 읽는다. */
    private ResultActions detail(JsonNode data) throws Exception {
        return mvc.perform(get("/api/reservations/{no}", data.get("reservationNo").asString())
                .header("X-Reservation-Token", data.get("accessToken").asString())).andExpect(status().isOk());
    }

    /** 성인 한 명의 판매가와 정액 예약금을 설정하고 같은 금액으로 신청한다. */
    private ResultActions apply(String plan, long price, long deposit, boolean receipt) throws Exception {
        jdbc.update("update departure_price set price = ? where departure_id = 4001 and age_type = 'ADULT'", price);
        jdbc.update("update travel_product set deposit_amount = ? where id = 401", deposit);
        var form = mapper.readTree(ReservationApplyApiTest.VALID).asObject();
        form.put("paymentMethod", "CARD").put("paymentPlan", plan).put("cashReceiptRequested", receipt)
                .put("expectedTotalAmount", price).put("expectedDepositAmount", deposit);
        return mvc.perform(withCsrf(mvc, post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(form))));
    }

    @ParameterizedTest
    @CsvSource({"FULL,FIXED,99,1,100,99,200", "DEPOSIT,FIXED,199,1,200,100,200", "DEPOSIT,RATE,199,1,200,100,200",
            "DEPOSIT,FIXED,199,0,199,100,400", "DEPOSIT,FIXED,99,101,200,99,400", "DEPOSIT,RATE,199,,199,99,400",
            "DEPOSIT,FIXED,199,0,200,100,409", "DEPOSIT,FIXED,99,101,200,100,409"})
    @DisplayName("1인실을 반영한 총액·예약금이 바뀌면 409를 먼저 주고, 같으면 각 카드 결제액이 100원 이상인지 본다")
    void singleRoom(String plan, String type, long adult, Long room, long total, long deposit, int expected) throws Exception {
        jdbc.update("update terms set terms_type = 'OVERSEAS_TRAVEL' where id = 4103");
        jdbc.update("update travel_product set region_type = 'OVERSEAS', deposit_amount = 100 where id = 401");
        if ("RATE".equals(type)) {
            jdbc.update("update travel_product set deposit_type = 'RATE', deposit_amount = null, deposit_rate = 50 where id = 401");
        }
        jdbc.update("update departure_price set price = ? where departure_id = 4001 and age_type = 'ADULT'", adult);
        var form = mapper.readTree(ReservationApplyApiTest.VALID).asObject().put("paymentMethod", "CARD");
        form.put("paymentPlan", plan).put("expectedTotalAmount", total).put("expectedDepositAmount", deposit);
        if (room != null) {
            jdbc.update("insert into product_option (id, product_id, option_type, name, price, visible) "
                    + "values (4501, 401, 'SINGLE_ROOM', '1인실 추가', ?, true)", room);
            form.putArray("options").addObject().put("optionId", 4501).put("qty", 1);
        }
        var result = mvc.perform(withCsrf(mvc, post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsBytes(form))))
                .andExpect(status().is(expected));
        if (expected == 200) {
            assertThat(jdbc.queryForObject("select total_amount from reservation where payment_method = 'CARD'", Long.class))
                    .isEqualTo(total);
            assertThat(jdbc.queryForObject("select price from reservation_option", Long.class)).isEqualTo(room);
            jdbc.update("update product_option set price = 50000 where id = 4501");
            var data = mapper.readTree(result.andReturn().getResponse().getContentAsByteArray()).get("data");
            mvc.perform(withCsrf(mvc, post("/api/reservations/{no}/card-payments", data.get("reservationNo").asString())
                            .header("X-Reservation-Token", data.get("accessToken").asString())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.amount").value(100));
        } else {
            result.andExpect(jsonPath("$.error.code").value(expected == 409 ? "RESERVATION_PRICE_CHANGED" : "INVALID_INPUT"));
            if (expected == 400) {
                result.andExpect(jsonPath("$.error.fieldErrors[0].field").value("paymentMethod"));
            }
            assertUnchanged();
        }
    }

    @ParameterizedTest
    @CsvSource({"FULL,0,100,false,paymentMethod", "FULL,99,100,false,paymentMethod",
            "DEPOSIT,200,99,false,paymentMethod", "DEPOSIT,199,100,false,paymentMethod",
            "FULL,500000,100,true,cashReceiptRequested", "DEPOSIT,100,100,false,paymentPlan"})
    @DisplayName("100원 미만 결제와 현금영수증 신청, 잔금 없는 분납은 해당 칸 오류를 주고 예약과 좌석 점유가 남지 않는다")
    void invalid(String plan, long total, long deposit, boolean receipt, String field) throws Exception {
        apply(plan, total, deposit, receipt).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
        assertUnchanged();
    }

    @ParameterizedTest
    @CsvSource({"REQUESTED,0,0,100,PAYABLE", "REQUESTED,0,-1,100,CLOSED", "CONFIRMED,0,-1,100,PAYABLE",
            "REQUESTED,1,-1,100,PAYABLE", "REQUESTED,0,1,99,CLOSED", "CANCELLED,0,1,100,NONE"})
    @DisplayName("자동 해제 설정과 무관하게 첫 입금 기한은 같은 초까지 지키고 확정·유아 동반은 기한 뒤에도 받는다")
    void guide(String status, int infants, int seconds, long amount, String state) throws Exception {
        var data = accepted("FULL", 100);
        jdbc.update("""
                update reservation set status = ?, pax_infant = ?, total_amount = ?,
                  deposit_due_at = timestamptz '2026-12-01 12:00:00+09' + ? * interval '1 second'
                where reservation_no = ?
                """, status, infants, amount, seconds, data.get("reservationNo").asString());
        detail(data).andExpect(jsonPath("$.data.cardPayment.state").value(state));
    }

    @Test
    @DisplayName("정정한 입금만 남은 예약접수도 출발일이 지나면 첫 카드 결제를 받지 않는다")
    void departedAfterVoid() throws Exception {
        var data = accepted("FULL", 100);
        jdbc.update("update travel_departure set departure_date = date '2026-11-30' where id = 4001");
        jdbc.update("insert into payment (reservation_id, payment_type, method, amount, paid_at, voided_at) "
                + "select id, 'FULL', 'BANK_TRANSFER', 100, now(), now() from reservation");
        detail(data).andExpect(jsonPath("$.data.cardPayment.state").value("CLOSED"));
    }

    @Test
    @DisplayName("결제 수단은 코드로만 고르고 숫자로 카드를 지정할 수 없다")
    void rejectNumericMethod() throws Exception {
        var form = mapper.readTree(ReservationApplyApiTest.VALID).asObject().put("paymentMethod", 1);
        mvc.perform(withCsrf(mvc, post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(form))))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.fieldErrors[0].field").value("paymentMethod"));
        assertThat(jdbc.queryForObject("select count(*) from reservation", Integer.class)).isZero();
    }

    @ParameterizedTest
    @CsvSource({"FULL,100", "DEPOSIT,200"})
    @DisplayName("전액과 분납 모두 100원은 카드로 접수하고 통신이 막히면 상세는 결제 불가, 주문 준비는 409다")
    void accepts(String plan, long total) throws Exception {
        var data = accepted(plan, total);
        mvc.perform(get("/api/departures/4001")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentMethods").value(contains("BANK_TRANSFER", "CARD")));
        detail(data).andExpect(jsonPath("$.data.paymentMethod").value("CARD"))
                .andExpect(jsonPath("$.data.cardPayment.payBy").value("RESERVATION_TOKEN"))
                .andExpect(jsonPath("$.data.cardPayment.state").value("PAYABLE"))
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value(plan))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(100));
        when(methods.clientKey()).thenReturn(null);
        detail(data).andExpect(jsonPath("$.data.cardPayment.state").value("UNAVAILABLE"));
        when(methods.clientKey()).thenCallRealMethod();
        when(gateway.isAvailable()).thenReturn(false);
        detail(data).andExpect(jsonPath("$.data.cardPayment.state").value("UNAVAILABLE"));
        mvc.perform(withCsrf(mvc, post("/api/reservations/{no}/card-payments", data.get("reservationNo").asString())
                        .header("X-Reservation-Token", data.get("accessToken").asString())))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_UNAVAILABLE"));
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }
}
