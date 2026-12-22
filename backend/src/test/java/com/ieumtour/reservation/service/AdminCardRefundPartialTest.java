package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.dto.AdminRefundRequest;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@WithLoginAdmin
@Import(TestcontainersConfig.class)
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class AdminCardRefundPartialTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminRefundService refunds;
    @MockitoBean CardPaymentGateway gateway;

    /** 예약금 20만원을 카드로 결제하고 잔금 주문은 준비만 한 상태다. */
    @BeforeEach
    void prepare() {
        jdbc.update("""
                update reservation set payment_method = 'CARD', payment_plan = 'DEPOSIT',
                    payment_status = 'DEPOSIT_PAID', balance_due_at = '2026-12-06 18:00+09',
                    pax_child = 1, pax_infant = 0 where id = 7101
                """);
        jdbc.update("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                    expires_at, status, payment_key, request_id, confirm_started_at, approved_at)
                values (81, 7101, 'deposit', 'DEPOSIT', 200000, now(), now(), 'APPROVED',
                    'sample-deposit', gen_random_uuid(), now(), now()),
                    (82, 7101, 'balance', 'BALANCE', 828000, now(), now(), 'READY', null, null, null, null)
                """);
        jdbc.update("""
                insert into payment (id, reservation_id, payment_type, method, amount, paid_at, pg_tid, card_payment_attempt_id)
                values (91, 7101, 'DEPOSIT', 'CARD', 200000, now(), 'sample-deposit', 81)
                """);
    }

    /** 허용한 조회 외에 승인·취소·추가 조회가 없는지 확인한다. */
    @AfterEach
    void noOtherRequests() {
        verifyNoMoreInteractions(gateway);
    }

    @Test
    @DisplayName("등록 트랜잭션 밖에서 한 번 조회하고 성공한 뒤에만 잔금 주문을 닫고 좌석을 돌려준다")
    void lookupOutsideTransaction() throws Exception {
        lookup(() -> assertUnchanged("REQUESTED"));
        register(200_000, 10_000).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.refundAmount").value(190_000))
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUND_PENDING"));
        verifyLookup();
        assertThat(balanceStatus()).isEqualTo("EXPIRED");
        assertThat(reservedSeats()).isEqualTo(2);
        assertThat(jdbc.queryForList("select amount from card_cancellation where payment_id = 91", Long.class))
                .containsExactly(190_000L);
    }

    @ParameterizedTest
    @CsvSource({"false,200000,sample-deposit", "true,0,sample-deposit", "true,199999,sample-deposit", "true,200000,other"})
    @DisplayName("부분취소 불가·잔액 차이·다른 결제 응답이면 주문과 예약·좌석·환불을 그대로 둔다")
    void unavailable(boolean allowed, long balance, String key) throws Exception {
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup("sample-deposit")).thenReturn(payment(allowed, balance, key));
        conflict("CARD_PARTIAL_CANCEL_UNAVAILABLE");
        verifyLookup();
        assertUnchanged("REQUESTED");
    }

    @ParameterizedTest
    @CsvSource({"other,KRW,200000", "deposit,USD,200000", "deposit,KRW,200001"})
    @DisplayName("결제 키와 잔액이 같아도 주문번호·통화·승인 총액 중 하나가 다르면 예약·좌석·환불을 그대로 둔다")
    void anotherApproval(String orderId, String currency, long total) throws Exception {
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup("sample-deposit")).thenReturn(
                payment(orderId, currency, total, true, 200_000, "sample-deposit"));
        conflict("CARD_PARTIAL_CANCEL_UNAVAILABLE");
        verifyLookup();
        assertUnchanged("REQUESTED");
    }

    @Test
    @DisplayName("조회 실패는 부분취소 불가와 구별한다")
    void lookupFailed() throws Exception {
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup("sample-deposit")).thenReturn(
                new CardPaymentGateway.Failure(CardPaymentGateway.FailureType.CHECK_REQUIRED, null));
        conflict("CARD_PAYMENT_UNAVAILABLE");
        verifyLookup();
        assertUnchanged("REQUESTED");
    }

    @Test
    @DisplayName("시험용 키가 없으면 업체에 묻지 않고 예약을 유지한다")
    void missingKey() throws Exception {
        when(gateway.isAvailable()).thenReturn(false);
        conflict("CARD_PAYMENT_UNAVAILABLE");
        verify(gateway).isAvailable();
        assertUnchanged("REQUESTED");
    }

    @Test
    @DisplayName("입금액·상태·수수료가 맞지 않으면 업체를 부르지 않는다")
    void invalidBeforeLookup() throws Exception {
        register(150_000, 160_000).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));
        register(200_000, 200_001).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        assertUnchanged("REQUESTED");
        jdbc.update("update reservation set status = 'CONFIRMED' where id = 7101");
        conflict("RESERVATION_INVALID_STATUS");
        assertUnchanged("CONFIRMED");
        verifyNoInteractions(gateway);
    }

    @ParameterizedTest
    @ValueSource(strings = {"CONFIRMING", "CHECK_REQUIRED"})
    @DisplayName("잔금 승인 결과를 기다리면 받은 금액보다 먼저 주문 오류를 알리고 조회하지 않는다")
    void openOrder(String state) throws Exception {
        jdbc.update("""
                update card_payment_attempt set status = ?, payment_key = gen_random_uuid(),
                    request_id = gen_random_uuid(), confirm_started_at = now() where id = 82
                """, state);
        register(150_000, 10_000).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_IN_PROGRESS"));
        assertThat(balanceStatus()).isEqualTo(state);
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("조회하는 사이 다른 관리자가 전액 취소하면 먼저 등록된 환불 하나만 남는다")
    void cancelledDuringLookup() throws Exception {
        lookup(() -> refunds.create(7101, request(0), 9002));
        conflict("RESERVATION_INVALID_STATUS");
        verifyLookup();
        assertThat(jdbc.queryForList("select created_by from refund", Long.class)).containsExactly(9002L);
        assertThat(jdbc.queryForList("select amount from card_cancellation", Long.class)).containsExactly(200_000L);
        assertThat(reservedSeats()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({"92,200000", "91,205000"})
    @DisplayName("조회한 뒤 받은 돈이나 입금 번호가 바뀌면 부분취소를 등록하지 않는다")
    void changedDuringLookup(long id, long amount) throws Exception {
        lookup(() -> jdbc.update("update payment set id = ?, amount = ? where id = 91", id, amount));
        conflict("REFUND_AMOUNT_CHANGED");
        verifyLookup();
        assertUnchanged("REQUESTED");
    }

    @Test
    @DisplayName("조회한 뒤 승인 주문이 바뀌면 받은 돈과 배분이 같아도 부분취소를 등록하지 않는다")
    void orderChangedDuringLookup() throws Exception {
        lookup(() -> jdbc.update("update card_payment_attempt set order_id = 'changed' where id = 81"));
        conflict("REFUND_AMOUNT_CHANGED");
        verifyLookup();
        assertUnchanged("REQUESTED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"amount = 210000", "payment_key = 'other'", "payment_type = 'FULL'",
            "status = 'FAILED', approved_at = null"})
    @DisplayName("부분취소할 입금이 승인 주문과 맞지 않으면 업체에 묻지 않고 예약을 유지한다")
    void orderMismatch(String change) throws Exception {
        jdbc.update("update card_payment_attempt set " + change + " where id = 81");
        conflict("CARD_PARTIAL_CANCEL_UNAVAILABLE");
        verifyNoInteractions(gateway);
        assertUnchanged("REQUESTED");
    }

    @Test
    @DisplayName("세 인자로 바로 등록해도 부분취소 확인을 건너뛸 수 없다")
    void uncheckedPartial() {
        assertThatThrownBy(() -> refunds.create(7101, request(10_000), 9001))
                .isInstanceOfSatisfying(BusinessException.class, ex ->
                        assertThat(ex.getErrorCode()).isEqualTo(ReservationErrorCode.REFUND_AMOUNT_CHANGED));
        verifyNoInteractions(gateway);
        assertUnchanged("REQUESTED");
    }

    @Test
    @DisplayName("수수료가 받은 돈과 같아 환불액이 0원이면 업체를 부르지 않고 예약과 좌석만 처리한다")
    void feeOnly() throws Exception {
        register(200_000, 200_000).andExpect(status().isOk()).andExpect(jsonPath("$.data.refundAmount").value(0));
        assertThat(jdbc.queryForList("select id from refund")).isEmpty();
        assertThat(reservedSeats()).isEqualTo(2);
        verifyNoInteractions(gateway);
    }

    @Test
    @DisplayName("전액 취소와 무통장 환불은 업체를 한 번도 부르지 않는다")
    void noLookup() throws Exception {
        register(200_000, 0).andExpect(status().isOk()).andExpect(jsonPath("$.data.refundAmount").value(200_000));
        jdbc.update("update travel_departure set reserved_pax = 1 where id = 1051");
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (7102, 'DEPOSIT', 'BANK_TRANSFER', 100000, now())
                """);
        mvc.perform(withCsrf(mvc, post("/api/admin/reservations/7102/refunds").contentType("application/json").content("""
                {"fromStatus":"CONFIRMED","status":"CANCELLED","reasonType":"CUSTOMER","reason":"일정 변경",
                 "expectedPaidTotal":100000,"cancelFee":5000}
                """))).andExpect(status().isOk()).andExpect(jsonPath("$.data.refundAmount").value(95_000));
        assertThat(jdbc.queryForList("select refund_amount from refund order by id", Long.class))
                .containsExactly(200_000L, 95_000L);
        assertThat(jdbc.queryForObject("select reserved_pax from travel_departure where id = 1051", Integer.class))
                .isZero();
        verifyNoInteractions(gateway);
    }

    /** 업체가 응답하기 전에 별도 작업을 끝내 잠금 뒤 재확인하는 상황을 만든다. */
    private void lookup(Runnable duringLookup) {
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup("sample-deposit")).thenAnswer(call -> {
            assertThat(isActualTransactionActive()).isFalse();
            duringLookup.run();
            return payment(true, 200_000, "sample-deposit");
        });
    }

    /** 예약금 결제에 대한 업체 응답을 만든다. */
    private CardPaymentGateway.Payment payment(boolean allowed, long balance, String key) {
        return payment("deposit", "KRW", 200_000, allowed, balance, key);
    }

    /** 승인 주문과 대조할 칸까지 바꾼 업체 응답을 만든다. */
    private CardPaymentGateway.Payment payment(String orderId, String currency, long total, boolean allowed,
            long balance, String key) {
        return new CardPaymentGateway.Payment(orderId, key, currency, total, balance, "카드", false, "DONE",
                Instant.parse("2026-12-01T00:00:00Z"), allowed, List.of());
    }

    /** 예약금 결제만 한 번 조회한다. */
    private void verifyLookup() {
        verify(gateway).isAvailable();
        verify(gateway).lookup("sample-deposit");
    }

    /** 서비스에 직접 넘길 취소 요청을 만든다. */
    private AdminRefundRequest.Create request(long fee) {
        return new AdminRefundRequest.Create(ReservationStatus.REQUESTED, ReservationStatus.CANCELLED,
                ReasonType.CUSTOMER, "일정 변경", BigDecimal.valueOf(200_000), BigDecimal.valueOf(fee));
    }

    /** 관리자가 화면에서 본 금액과 수수료로 신청한다. */
    private ResultActions register(long total, long fee) throws Exception {
        return mvc.perform(withCsrf(mvc, post("/api/admin/reservations/7101/refunds").contentType("application/json")
                .content("""
                        {"fromStatus":"REQUESTED","status":"CANCELLED","reasonType":"CUSTOMER","reason":"일정 변경",
                         "expectedPaidTotal":%d,"cancelFee":%d}
                        """.formatted(total, fee))));
    }

    /** 부분취소가 필요한 요청의 거절 사유를 본다. */
    private void conflict(String code) throws Exception {
        register(200_000, 10_000).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value(code));
    }

    /** 예약·결제·좌석·준비 주문이 그대로이고 환불·카드 취소·이력이 없다. */
    private void assertUnchanged(String state) {
        assertThat(jdbc.queryForMap("select status, payment_status from reservation where id = 7101"))
                .containsEntry("status", state).containsEntry("payment_status", "DEPOSIT_PAID");
        assertThat(reservedSeats()).isEqualTo(5);
        assertThat(balanceStatus()).isEqualTo("READY");
        assertThat(jdbc.queryForList("select id from refund")).isEmpty();
        assertThat(jdbc.queryForList("select id from card_cancellation")).isEmpty();
        assertThat(jdbc.queryForList("select id from reservation_status_history")).isEmpty();
    }

    /** 출발건에 잡힌 좌석 수를 읽는다. */
    private int reservedSeats() {
        return jdbc.queryForObject("select reserved_pax from travel_departure where id = 1011", Integer.class);
    }

    /** 잔금 주문이 닫혔는지 본다. */
    private String balanceStatus() {
        return jdbc.queryForObject("select status from card_payment_attempt where id = 82", String.class);
    }
}
