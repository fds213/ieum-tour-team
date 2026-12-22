package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.service.DepartureSeatService;
import com.ieumtour.reservation.repository.CardPaymentAttemptRepository;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@WithLoginAdmin
@Import(TestcontainersConfig.class)
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationCardPaymentGuardTest {
    private static final String RESERVATION = "/api/admin/reservations/7101";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReservationRepository reservations;
    @Autowired ReservationUnpaidReleaseService release;
    @MockitoSpyBean Clock clock;
    @MockitoSpyBean DepartureSeatService seats;
    @MockitoSpyBean CardPaymentAttemptRepository attempts;
    @MockitoBean CardPaymentGateway gateway;

    /** 금요일 18시, 기한이 지난 7101 세 자리와 7103·7105 각 한 자리가 잡혀 있다. */
    @BeforeEach
    void prepare() {
        doReturn(Instant.parse("2026-12-04T09:00:00Z")).when(clock).instant();
        jdbc.update("update reservation set payment_method = 'CARD', pax_child = 1, pax_infant = 0 where id = 7101");
        jdbc.update("update reservation set payment_status = 'UNPAID' where id = 7103");
        jdbc.update("update reservation set status = 'CONFIRMED', payment_method = 'CARD' where id = 7105");
    }

    /** 취소 가능 여부는 잠근 주문으로만 판단한다. */
    @AfterEach
    void noGatewayCall() {
        verifyNoInteractions(gateway);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELLED", "REJECTED"})
    @DisplayName("직접 취소·거절은 준비 주문을 닫고 세 자리만 한 번 돌려준다")
    void directReady(String target) throws Exception {
        order(7101, "READY");
        changeStatus(target).andExpect(status().isOk());
        changeStatus(target).andExpect(status().isConflict());
        assertReleased(target);
    }

    @ParameterizedTest
    @CsvSource({"CANCELLED,CONFIRMING", "CANCELLED,CHECK_REQUIRED", "REJECTED,CONFIRMING", "REJECTED,CHECK_REQUIRED"})
    @DisplayName("아직 입금이 없어도 카드 승인 중·확인 필요이면 직접 취소·거절을 막는다")
    void directBlocked(String target, String state) throws Exception {
        order(7101, state);
        var before = snapshot();
        conflict(changeStatus(target), "CARD_PAYMENT_IN_PROGRESS");
        assertUnchanged(before);
    }

    @Test
    @DisplayName("환불 등록은 준비한 잔금 주문을 닫고 예약금만 환불대기로 남긴다")
    void refundReady() throws Exception {
        payDeposit();
        order(7101, "READY");
        refund(200000).andExpect(status().isOk()).andExpect(jsonPath("$.data.refundAmount").value(200000));
        refund(200000).andExpect(status().isConflict());
        assertReleased("CANCELLED");
        assertThat(jdbc.queryForList("select status from refund", String.class)).containsExactly("PENDING");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMING", "CHECK_REQUIRED"})
    @DisplayName("환불 등록은 받은 돈이 맞아도 잔금 확인 중이면 막고 금액 차이보다 카드 주문을 먼저 알린다")
    void refundBlocked(String state) throws Exception {
        payDeposit();
        order(7101, state);
        var before = snapshot();
        conflict(refund(200000), "CARD_PAYMENT_IN_PROGRESS");
        conflict(refund(100000), "CARD_PAYMENT_IN_PROGRESS");
        conflict(changeStatus("CANCELLED"), "CARD_PAYMENT_IN_PROGRESS");
        assertUnchanged(before);
    }

    @Test
    @DisplayName("준비 주문을 닫은 뒤 받은 돈이 다르면 환불 등록과 주문 닫기를 함께 되돌린다")
    void refundRollsBack() throws Exception {
        payDeposit();
        order(7101, "READY");
        var before = snapshot();
        conflict(refund(100000), "REFUND_AMOUNT_CHANGED");
        conflict(changeStatus("CANCELLED"), "RESERVATION_REFUND_REQUIRED");
        assertUnchanged(before);
    }

    @Test
    @DisplayName("미입금 자동 해제는 준비 주문을 닫고 다시 검사해도 한 번만 좌석을 돌려준다")
    void releaseReady() {
        order(7101, "READY");
        var job = new ReservationUnpaidReleaseJob(reservations, release, clock);
        job.run();
        job.run();
        assertReleased("CANCELLED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMING", "CHECK_REQUIRED"})
    @DisplayName("자동 해제는 승인 중·확인 필요를 건너뛰고 실패로 끝난 다음 검사에서만 해제한다")
    void releaseAfterFailure(String state) {
        order(7101, state);
        var before = snapshot();
        var job = new ReservationUnpaidReleaseJob(reservations, release, clock);
        job.run();
        assertUnchanged(before);
        jdbc.update("update card_payment_attempt set status = 'FAILED', result_code = 'ABORTED' where reservation_id = 7101");
        job.run();
        job.run();
        assertStatus("CANCELLED", 2);
        assertThat(orderState(7101)).isEqualTo("FAILED");
        verify(seats).releaseSeats(1011L, 3);
    }

    @Test
    @DisplayName("행사취소는 준비 주문을 모두 닫고 대상 세 예약의 다섯 자리를 한 번에 돌려준다")
    void departureReady() throws Exception {
        order(7101, "READY");
        order(7105, "READY");
        cancelDeparture().andExpect(status().isOk());
        cancelDeparture().andExpect(status().isConflict());
        assertStatus("CANCELLED", 0);
        verify(seats).releaseSeats(1011L, 5);
        assertThat(orderState(7101)).isEqualTo("EXPIRED");
        assertThat(orderState(7105)).isEqualTo("EXPIRED");
        assertThat(jdbc.queryForObject("select status from travel_departure where id = 1011", String.class))
                .isEqualTo("CANCELLED");
        assertThat(jdbc.queryForList("select status from reservation where id in (7103, 7105)", String.class))
                .containsExactly("CANCELLED", "CANCELLED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMING", "CHECK_REQUIRED"})
    @DisplayName("행사취소는 뒤 예약이 승인 중·확인 필요이면 앞 예약의 준비 주문과 출발건까지 되돌린다")
    void departureBlocked(String state) throws Exception {
        order(7101, "READY");
        order(7105, state);
        var before = snapshot();
        conflict(cancelDeparture(), "DEPARTURE_INVALID_STATUS")
                .andExpect(jsonPath("$.error.message").value(
                        "카드 결제를 확인하고 있는 예약이 있어 행사취소할 수 없습니다. 예약 상세에서 결제를 확인해 주세요."));
        assertUnchanged(before);
    }

    @Test
    @DisplayName("카드 승인 중에도 미입금 예약을 확정할 수 있고 주문과 좌석은 그대로다")
    void confirmDuringApproval() throws Exception {
        order(7101, "CONFIRMING");
        changeStatus("CONFIRMED").andExpect(status().isOk());
        assertStatus("CONFIRMED", 5);
        assertThat(orderState(7101)).isEqualTo("CONFIRMING");
    }

    @Test
    @DisplayName("무통장 예약은 카드 주문을 조회하지 않고 취소한다")
    void bankTransfer() throws Exception {
        jdbc.update("update reservation set payment_method = 'BANK_TRANSFER' where id = 7101");
        changeStatus("CANCELLED").andExpect(status().isOk());
        assertStatus("CANCELLED", 2);
        verifyNoInteractions(attempts);
    }

    @Test
    @DisplayName("카드 예약의 수동 입금 등록·정정은 409, 추가요금 등록은 400이고 입금과 이력은 그대로다")
    void manualPayment() throws Exception {
        payDeposit();
        var before = snapshot();
        conflict(register("BALANCE"), "PAYMENT_NOT_EDITABLE");
        register("EXTRA").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        conflict(send(patch(RESERVATION + "/payments/8001/void"), """
                {"reason":"중복 등록"}
                """), "PAYMENT_NOT_EDITABLE");
        assertUnchanged(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDING", "DONE"})
    @DisplayName("카드 환불의 이체 완료는 처리 여부보다 결제 수단을 먼저 확인한다")
    void bankCompletion(String state) throws Exception {
        payDeposit();
        jdbc.update("update reservation set status = 'CANCELLED', payment_status = ? where id = 7101",
                state.equals("DONE") ? "REFUNDED" : "REFUND_PENDING");
        jdbc.update("""
                insert into refund (id, reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                values (8101, 7101, 'CUSTOMER', 200000, 0, 200000, 'PENDING')
                """);
        if (state.equals("DONE")) {
            jdbc.update("update refund set status = 'DONE', processed_by = 9001, refunded_at = now() where id = 8101");
        }
        var before = snapshot();
        conflict(send(patch("/api/admin/refunds/8101"), """
                {"fromStatus":"PENDING","status":"DONE","refundBank":"예시은행","refundAccount":"0000000000",
                 "refundHolder":"예시예약자"}
                """), "REFUND_METHOD_MISMATCH");
        assertUnchanged(before);
    }

    /** 잔금 결제에 앞서 카드로 받은 예약금과 승인 주문을 넣는다. */
    private void payDeposit() {
        jdbc.update("""
                update reservation set payment_plan = 'DEPOSIT', balance_due_at = '2026-12-06 18:00+09',
                    payment_status = 'DEPOSIT_PAID' where id = 7101
                """);
        jdbc.update("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                    expires_at, status, payment_key, request_id, confirm_started_at, approved_at)
                values (8000, 7101, 'deposit', 'DEPOSIT', 200000, now(), now(), 'APPROVED',
                    gen_random_uuid(), gen_random_uuid(), now(), now())
                """);
        jdbc.update("""
                insert into payment (id, reservation_id, payment_type, method, amount, paid_at, pg_tid, card_payment_attempt_id)
                values (8001, 7101, 'DEPOSIT', 'CARD', 200000, now(), gen_random_uuid(), 8000)
                """);
    }

    /** 전액 또는 잔금 주문을 준비하고, 승인 요청이 시작된 경우에만 요청 정보를 더한다. */
    private void order(long id, String state) {
        jdbc.update("""
                insert into card_payment_attempt (reservation_id, order_id, payment_type, amount, due_at, expires_at, status)
                select id, gen_random_uuid(), case when payment_plan = 'FULL' then 'FULL' else 'BALANCE' end,
                    case when payment_plan = 'FULL' then total_amount else total_amount - deposit_amount end,
                    coalesce(balance_due_at, deposit_due_at), '2026-12-03 23:59:59+09', 'READY'
                from reservation where id = ?
                """, id);
        if (!state.equals("READY")) {
            jdbc.update("""
                    update card_payment_attempt set status = ?, payment_key = gen_random_uuid(),
                        request_id = gen_random_uuid(), confirm_started_at = now()
                    where reservation_id = ? and status = 'READY'
                    """, state, id);
        }
    }

    /** 이미 승인된 예약금 주문을 제외하고 이번 주문의 결과를 읽는다. */
    private String orderState(long id) {
        return jdbc.queryForObject("select status from card_payment_attempt where reservation_id = ? and status <> 'APPROVED'",
                String.class, id);
    }

    /** 주문 닫기와 예약 상태 변경, 한 번의 좌석 반환이 함께 저장됐는지 본다. */
    private void assertReleased(String target) {
        assertStatus(target, 2);
        assertThat(orderState(7101)).isEqualTo("EXPIRED");
        verify(seats).releaseSeats(1011L, 3);
    }

    /** 예약과 상태 이력, 출발건에 남은 확보 좌석 수를 확인한다. */
    private void assertStatus(String target, int reserved) {
        assertThat(jdbc.queryForObject("select status from reservation where id = 7101", String.class)).isEqualTo(target);
        assertThat(jdbc.queryForList("""
                select to_value from reservation_status_history where reservation_id = 7101 and field = 'STATUS'
                """, String.class)).containsExactly(target);
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class))
                .isEqualTo(reserved);
    }

    /** 같은 출발건의 다른 예약과 주문도 비교하되 결제 식별값은 읽지 않는다. */
    private List<List<Map<String, Object>>> snapshot() {
        return List.of(
                jdbc.queryForList("select * from travel_departure where id = 1011"),
                jdbc.queryForList("select * from reservation where departure_id = 1011 order by id"),
                jdbc.queryForList("select * from reservation_status_history order by id"),
                jdbc.queryForList("select id, status, updated_at from card_payment_attempt order by id"),
                jdbc.queryForList("select id, amount, voided_at, updated_at from payment order by id"),
                jdbc.queryForList("select * from refund order by id"));
    }

    /** 되돌린 결과와 함께 좌석 반환 자체가 없었는지도 본다. */
    private void assertUnchanged(List<List<Map<String, Object>>> before) {
        assertThat(snapshot()).isEqualTo(before);
        verify(seats, never()).releaseSeats(anyLong(), anyInt());
    }

    /** 상태 충돌의 이유를 구분한다. */
    private ResultActions conflict(ResultActions response, String code) throws Exception {
        return response.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value(code));
    }

    /** 직접 취소·거절 또는 확정을 요청한다. */
    private ResultActions changeStatus(String target) throws Exception {
        return send(patch(RESERVATION + "/status"), """
                {"fromStatus":"REQUESTED","fromPaymentStatus":"UNPAID","status":"%s","reason":"일정 변경"}
                """.formatted(target));
    }

    /** 직접 취소와 환불 등록을 함께 요청한다. */
    private ResultActions refund(int expected) throws Exception {
        return send(post(RESERVATION + "/refunds"), """
                {"fromStatus":"REQUESTED","status":"CANCELLED","reasonType":"CUSTOMER","reason":"일정 변경",
                 "expectedPaidTotal":%d,"cancelFee":0}
                """.formatted(expected));
    }

    /** 같은 출발건에 묶인 예약을 모두 취소한다. */
    private ResultActions cancelDeparture() throws Exception {
        return send(post("/api/admin/departures/1011/cancel"), """
                {"fromStatus":"OPEN","reasonType":"AGENCY","confirmationDate":"2026-12-10"}
                """);
    }

    /** 관리자가 입금 유형을 골라 수동으로 입력한다. */
    private ResultActions register(String type) throws Exception {
        return send(post(RESERVATION + "/payments"), """
                {"paymentType":"%s","amount":828000,"depositorName":"예시","paidAt":"2026-12-04T12:00:00+09:00",
                 "requestId":"10000000-0000-0000-0000-000000000001"}
                """.formatted(type));
    }

    /** 관리자 로그인 상태에서 CSRF 확인을 거쳐 요청한다. */
    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(withCsrf(mvc, request.contentType("application/json").content(body)));
    }
}
