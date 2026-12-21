package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.csrfCookie;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.reset;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.service.ReservationApplyService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.servlet.http.Cookie;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** 예약 신청 API(C-10, POST /api/reservations)의 응답과 필수 약관 누락 시 롤백을 확인한다. 시계 2026-12-01 12:00. */
@SpringBootTest(properties = {"CARD_PAYMENT_ENABLED=false", "TOSS_TEST_CLIENT_KEY=", "TOSS_TEST_SECRET_KEY="})
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationApplyApiTest {

    private static final String TRAVELER_LIMIT_MESSAGE = "한 번에 최대 99명까지 신청할 수 있습니다. 인원을 줄여 주세요.";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    JsonMapper mapper;

    @MockitoSpyBean
    ReservationApplyService applyService;

    @AfterEach
    void resetSpy() {
        reset(applyService);
    }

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

    @ParameterizedTest
    @CsvSource({"FIXED,50000,100000", "RATE,50000,110000", "FIXED,0,100000"})
    @WithLoginAdmin
    @Sql({"/member/fixtures.sql", "/reservation/apply-fixtures.sql"})
    @Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql", "/member/cleanup.sql"},
            executionPhase = AFTER_TEST_METHOD)
    @DisplayName("옵션을 포함해 금액을 계산하고 고객과 관리자 상세에서 신청 당시 스냅샷을 돌려준다")
    void savesAndReadsOptionSnapshot(String depositType, long price, long deposit) throws Exception {
        insertOption(price, true);
        if ("RATE".equals(depositType)) {
            jdbc.update("""
                    update travel_product set deposit_type = 'RATE', deposit_amount = null, deposit_rate = 20
                    where id = 401
                    """);
        }
        var request = optionRequest("[{\"optionId\":4501,\"qty\":1}]", 500_000 + price);
        request.put("paymentPlan", "DEPOSIT").put("expectedDepositAmount", deposit);
        var response = applyOptions(request).andExpect(status().isOk()).andReturn().getResponse();
        var created = mapper.readTree(response.getContentAsByteArray()).path("data");
        String number = created.path("reservationNo").asString();
        long id = jdbc.queryForObject("select id from reservation where reservation_no = ?", Long.class, number);

        assertSavedTravelersAndSeats(1, 6);
        assertThat(jdbc.queryForObject("select option_id from reservation_option where reservation_id = ?",
                Long.class, id)).isEqualTo(4501L);
        jdbc.update("update product_option set name = '수정된 이름', price = 22, visible = false where id = 4501");

        assertOptionDetail(mockMvc.perform(get("/api/reservations/{reservationNo}", number)
                .header("X-Reservation-Token", created.path("accessToken").asString())), price, deposit);
        assertOptionDetail(mockMvc.perform(get("/api/admin/reservations/{id}", id)), price, deposit);
        mockMvc.perform(get("/api/reservations/{reservationNo}", number).header("X-Reservation-Token", "other"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_ACCESS_DENIED"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            [null] | options
            [{},{}] | options
            [{"qty":1}] | options[0].optionId
            [{"optionId":0,"qty":1}] | options[0].optionId
            [{"optionId":4501}] | options[0].qty
            [{"optionId":4501,"qty":1.5}] | options[0].qty
            [{"optionId":4501,"qty":"1"}] | options[0].qty
            [{"optionId":4501,"qty":2}] | options
            """)
    @DisplayName("옵션 목록·항목 형식과 성인·아동 기준 수량 오류를 지정한 칸으로 돌려준다")
    void rejectsInvalidOptionInput(String options, String field) throws Exception {
        applyOptions(optionRequest(options, 500_000)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
        assertNoReservationOrSeatChange();
    }

    @ParameterizedTest
    @CsvSource({"false,4501", "true,4502"})
    @DisplayName("숨긴 옵션이나 다른 옵션 번호를 보내면 좌석 점유도 되돌린다")
    void rejectsUnavailableOption(boolean visible, long optionId) throws Exception {
        insertOption(50_000, visible);
        applyOptions(optionRequest("[{\"optionId\":" + optionId + ",\"qty\":1}]", 550_000))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("options"));
        assertNoReservationOrSeatChange();
    }

    @Test
    @DisplayName("DB의 옵션 단가가 상한을 넘으면 내부 오류로 거절하고 좌석을 되돌린다")
    void rejectsCorruptOptionPrice() throws Exception {
        insertOption(100_000_001L, true);
        applyOptions(optionRequest("[{\"optionId\":4501,\"qty\":1}]", 500_000))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
        assertNoReservationOrSeatChange();
    }

    @Test
    @DisplayName("옵션을 더한 예약 총액이 상한을 1원 넘으면 여행자 입력 오류로 거절한다")
    void rejectsOptionTotalOverLimit() throws Exception {
        insertOption(100_000_000L, true);
        jdbc.update("update departure_price set price = ? where departure_id = 4001 and age_type = 'ADULT'",
                99_900_000_001L);
        applyOptions(optionRequest("[{\"optionId\":4501,\"qty\":1}]", 100_000_000_001L))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("travelers"));
        assertNoReservationOrSeatChange();
    }

    @Test
    @DisplayName("옵션 단가 변경이 예상 총액에 반영되지 않으면 가격 재확인을 요구한다")
    void rejectsStaleOptionPrice() throws Exception {
        insertOption(60_000, true);
        applyOptions(optionRequest("[{\"optionId\":4501,\"qty\":1}]", 550_000))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_PRICE_CHANGED"));
        assertNoReservationOrSeatChange();
    }

    /** 고객과 관리자 상세에 네 가지 스냅샷 칸과 신청 금액이 남는지 확인한다. */
    private void assertOptionDetail(ResultActions response, long price, long deposit) throws Exception {
        response.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalAmount").value(500_000 + price))
                .andExpect(jsonPath("$.data.depositAmount").value(deposit))
                .andExpect(jsonPath("$.data.options.length()").value(1))
                .andExpect(jsonPath("$.data.options[0].name").value("1인실 추가"))
                .andExpect(jsonPath("$.data.options[0].qty").value(1))
                .andExpect(jsonPath("$.data.options[0].price").value(price))
                .andExpect(jsonPath("$.data.options[0].amount").value(price))
                .andExpect(jsonPath("$.data.options[0].optionId").doesNotHaveJsonPath());
    }

    /** 신청 시험 상품에 지정한 단가와 노출 상태로 1인실 옵션을 만든다. */
    private void insertOption(long price, boolean visible) {
        jdbc.update("""
                insert into product_option (id, product_id, option_type, name, price, visible)
                values (4501, 401, 'SINGLE_ROOM', '1인실 추가', ?, ?)
                """, price, visible);
    }

    /** 기존 신청 본문에 옵션과 화면이 확인한 총액을 넣는다. */
    private ObjectNode optionRequest(String options, long total) {
        ObjectNode request = (ObjectNode) mapper.readTree(VALID);
        request.set("options", mapper.readTree(options));
        return request.put("expectedTotalAmount", total);
    }

    /** CSRF 쿠키와 함께 옵션 신청 본문을 전송한다. */
    private ResultActions applyOptions(ObjectNode request) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(request))));
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "105"}, nullValues = "NULL")
    @DisplayName("정원을 비웠거나 자리가 충분하면 성인 99명을 접수한다")
    void accepts99Travelers(Integer capacity) throws Exception {
        jdbc.update("update travel_departure set max_pax = ? where id = 4001", capacity);

        applyTravelers(99, 0, 49_500_000L).andExpect(status().isOk());
        assertSavedTravelersAndSeats(99, 104);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "105"}, nullValues = "NULL")
    @DisplayName("정원을 비웠거나 자리가 충분해도 성인 100명은 저장이나 좌석 변경 없이 거절한다")
    void rejects100Travelers(Integer capacity) throws Exception {
        jdbc.update("update travel_departure set max_pax = ? where id = 4001", capacity);

        assertTravelerLimitError(applyTravelers(100, 0, 50_000_000L));
    }

    @Test
    @DisplayName("좌석을 쓰지 않는 무료 유아도 여행자 수에 포함해 100명은 거절하고 99명은 접수한다")
    void countsInfantsWithoutSeats() throws Exception {
        jdbc.update("update travel_departure set max_pax = 6 where id = 4001");
        jdbc.update("insert into departure_price (departure_id, age_type, price) values (4001, 'INFANT', 0)");
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false')");
        try {
            assertTravelerLimitError(applyTravelers(1, 99, 500_000L));
            applyTravelers(1, 98, 500_000L).andExpect(status().isOk());
            assertSavedTravelersAndSeats(99, 6);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    @Test
    @DisplayName("99명 이내라도 필요한 좌석이 부족하면 예약과 좌석 변경 없이 거절한다")
    void rejectsWithinLimitWhenSeatsAreInsufficient() throws Exception {
        applyTravelers(16, 0, 8_000_000L)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_FULL"));
        assertNoReservationOrSeatChange();
    }

    @Test
    @DisplayName("99명이라도 총액이 1,000억 원을 넘으면 총액 오류로 거절하고 좌석을 되돌린다")
    void stillChecksTotalAmountAt99Travelers() throws Exception {
        jdbc.update("update travel_departure set max_pax = null where id = 4001");
        jdbc.update("update departure_price set price = ? where departure_id = 4001 and age_type = 'ADULT'",
                1_100_000_000L);

        applyTravelers(99, 0, 108_900_000_000L)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("travelers"))
                .andExpect(jsonPath("$.error.fieldErrors[0].reason")
                        .value("예약 총액은 1,000억 원을 넘을 수 없습니다. 인원을 줄여 주세요."));
        assertNoReservationOrSeatChange();
    }

    /** 기본 요청의 여행자와 예상 총액을 바꿔 신청한다. */
    private ResultActions applyTravelers(int adults, int infants, long total) throws Exception {
        var request = (ObjectNode) mapper.readTree(VALID);
        var adult = (ObjectNode) request.path("travelers").get(0);
        var infant = adult.deepCopy();
        infant.put("ageType", "INFANT");
        request.putArray("travelers")
                .addAll(Collections.nCopies(adults, adult))
                .addAll(Collections.nCopies(infants, infant));
        request.put("expectedTotalAmount", total);
        return mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                .contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(request))));
    }

    /** 목록 전체 오류와 예약·여행자·좌석 수를 확인한다. */
    private void assertTravelerLimitError(ResultActions result) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors.length()").value(1))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("travelers"))
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value(TRAVELER_LIMIT_MESSAGE));
        assertNoReservationOrSeatChange();
    }

    /** 예약 한 건과 여행자 수, 기존 예약을 포함한 점유 좌석 수를 확인한다. */
    private void assertSavedTravelersAndSeats(int travelers, int reservedPax) {
        assertThat(jdbc.queryForObject("select count(*) from reservation where departure_id = 4001", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from reservation_traveler", Integer.class))
                .isEqualTo(travelers);
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(reservedPax);
    }

    @Test
    @DisplayName("예약 신청 경로는 트랜잭션과 좌석 점유 전에 예약자 휴대폰 본인인증 메서드를 거치고 신청에 성공한다")
    void verifiesBookerPhoneBeforeTransactionOnApplyPath() throws Exception {
        AtomicBoolean txActiveDuringVerify = new AtomicBoolean(true);
        AtomicInteger reservedPaxDuringVerify = new AtomicInteger(-1);
        doAnswer(invocation -> {
            txActiveDuringVerify.set(TransactionSynchronizationManager.isActualTransactionActive());
            reservedPaxDuringVerify.set(
                    jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class));
            return invocation.callRealMethod();
        }).when(applyService).verifyBookerPhone("01012345678");

        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.reservationNo").isNotEmpty());

        InOrder inOrder = inOrder(applyService);
        inOrder.verify(applyService).verifyBookerPhone("01012345678");
        inOrder.verify(applyService).apply(any(), isNull());
        assertThat(txActiveDuringVerify.get()).isFalse();
        assertThat(reservedPaxDuringVerify.get()).isEqualTo(5);
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 4001", Integer.class))
                .isEqualTo(6);
    }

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
                .andExpect(jsonPath("$.data.paymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.cashReceiptRequested").value(requested));
    }

    @Test
    @DisplayName("시험 키가 없으면 기존 카드 예약의 결제는 보류하고 무통장에는 카드 안내가 없다")
    void missingKey() throws Exception {
        var result = mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID)))
                .andExpect(status().isOk()).andReturn();
        var data = mapper.readTree(result.getResponse().getContentAsByteArray()).get("data");
        String number = data.get("reservationNo").asString();
        String token = data.get("accessToken").asString();
        mockMvc.perform(get("/api/reservations/{no}", number).header("X-Reservation-Token", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.cardPayment").value(org.hamcrest.Matchers.nullValue()));
        jdbc.update("update reservation set payment_method = 'CARD' where reservation_no = ?", number);
        mockMvc.perform(get("/api/reservations/{no}", number).header("X-Reservation-Token", token))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.cardPayment.state").value("UNAVAILABLE"));
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations/{no}/card-payments", number)
                        .header("X-Reservation-Token", token)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_UNAVAILABLE"));
        assertThat(jdbc.queryForObject("select count(*) from card_payment_attempt", Integer.class)).isZero();
    }

    @Test
    @DisplayName("카드 신청이 꺼져 있으면 신청서와 접수 모두 무통장만 허용한다")
    void cardDisabled() throws Exception {
        mockMvc.perform(get("/api/departures/4001")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentMethods").value(org.hamcrest.Matchers.contains("BANK_TRANSFER")));
        var form = mapper.readTree(VALID).asObject().put("paymentMethod", "CARD");
        mockMvc.perform(withCsrf(mockMvc, post("/api/reservations").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsBytes(form))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("paymentMethod"));
        assertNoReservationOrSeatChange();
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
            ", 2027-01-10, 2026-12-03T12:00:00+09:00",
            "0, 2027-01-10, 2026-12-01T23:59:59+09:00",
            "7, 2027-01-10, 2026-12-08T12:00:00+09:00",
            "30, 2027-01-10, 2026-12-31T12:00:00+09:00",
            "7, 2026-12-03, 2026-12-02T23:59:59+09:00",
            "7, 2026-12-01, 2026-12-01T23:59:59+09:00"
    })
    @DisplayName("신청 시각부터 기본 48시간을 주고 0일 설정과 출발 전날·당일 상한을 적용한다")
    void storesDepositDueAt(Integer releaseDays, LocalDate departureDate, OffsetDateTime expected) throws Exception {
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
        assertThat(depositDueAt).isEqualTo(expected);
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
    @CsvSource({"0, 200", "4, 200", "5, 200", "6, 400", "7, 400"})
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
