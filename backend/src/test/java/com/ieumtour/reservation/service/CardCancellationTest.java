package com.ieumtour.reservation.service;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive;

import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.service.CardPaymentGateway.Cancellation;
import com.ieumtour.reservation.service.CardPaymentGateway.Failure;
import com.ieumtour.reservation.service.CardPaymentGateway.FailureType;
import com.ieumtour.reservation.service.CardPaymentGateway.Payment;
import com.ieumtour.reservation.service.CardPaymentGateway.Result;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class CardCancellationTest {
    private static final String URL = "/api/admin/refunds/{id}/card-cancellations";
    private static final Failure LOST = new Failure(FailureType.CHECK_REQUIRED, null);
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired CardCancellationService service;
    @MockitoBean CardPaymentGateway gateway;
    private final List<String> calls = new ArrayList<>();
    private final List<UUID> keys = new ArrayList<>();
    private final List<Result> replies = new ArrayList<>();
    private final UUID balance = UUID.randomUUID(), deposit = UUID.randomUUID();

    /** 승인 두 건과 수수료 1만원을 뺀 환불을 준비한다. 호출 시점에 커밋된 키와 사유도 확인한다. */
    @BeforeEach
    void prepare() {
        clock.reset();
        db.update("update reservation set payment_method='CARD', status='CANCELLED', payment_status='REFUND_PENDING' where id=7101");
        db.update("""
                insert into card_payment_attempt (id,reservation_id,order_id,payment_type,amount,due_at,expires_at,
                    status,payment_key,request_id,confirm_started_at,approved_at)
                select id,7101,kind,kind,amount,now(),now(),'APPROVED',kind,gen_random_uuid(),now(),now()
                from (values (82,'BALANCE',70000),(81,'DEPOSIT',30000)) t(id,kind,amount)
                """);
        db.update("""
                insert into payment (id,reservation_id,payment_type,method,amount,paid_at,pg_tid,card_payment_attempt_id)
                select id,7101,payment_type,'CARD',amount,approved_at,payment_key,id from card_payment_attempt
                """);
        db.update("insert into refund (id,reservation_id,reason_type,paid_total,cancel_fee,refund_amount,status,created_at) "
                + "values (91,7101,'CUSTOMER',100000,10000,90000,'PENDING',?)", java.sql.Timestamp.from(clock.instant()));
        db.update("insert into card_cancellation (refund_id,payment_id,amount,status,request_id) values "
                + "(91,82,70000,'PENDING',?),(91,81,20000,'PENDING',?)", balance, deposit);
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup(any())).thenAnswer(i -> {
            assertThat(isActualTransactionActive()).isFalse();
            calls.add(i.getArgument(0));
            return replies.removeFirst();
        });
        when(gateway.cancel(any(), anyLong(), any(), any())).thenAnswer(i -> {
            assertThat(isActualTransactionActive()).isFalse();
            String type = i.getArgument(0);
            UUID id = i.getArgument(2);
            calls.add(type + i.getArgument(1, Long.class));
            keys.add(i.getArgument(3));
            assertThat(id).isEqualTo(type.equals("BALANCE") ? balance : deposit);
            var time = db.queryForObject("select requested_at from card_cancellation where request_id=?",
                    java.sql.Timestamp.class, id);
            assertThat(keys.getLast()).isEqualTo(CardCancellationKey.of(id, time.toInstant()));
            return replies.removeFirst();
        });
    }

    /** 예약금은 2만원만 취소하므로 1만원이 남는다. */
    private Payment payment(String type, long canceled) {
        return payment(type, canceled, true);
    }

    private Payment payment(String type, long canceled, boolean partialCancelable) {
        long total = type.equals("BALANCE") ? 70000 : 30000;
        return new Payment(type, type, "KRW", total, total - canceled, "카드", false, "PARTIAL_CANCELED",
                clock.instant(), partialCancelable, canceled == 0 ? List.of() : List.of(new Cancellation(
                "tx-marker-" + type, (type.equals("BALANCE") ? balance : deposit).toString(), canceled, "DONE", clock.instant())));
    }

    /** 관리자 화면의 본문 없는 요청. */
    private ResultActions send() throws Exception {
        return mvc.perform(withCsrf(mvc, post(URL, 91)));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("예약금 부분취소가 불가능하거나 조회가 실패하면 앞선 잔금도 취소하지 않는다")
    void blockedPartial(boolean lost) {
        org.mockito.Mockito.doAnswer(i -> {
            assertThat(isActualTransactionActive()).isFalse();
            calls.add("DEPOSIT");
            return lost ? LOST : payment("DEPOSIT", 0, false);
        }).when(gateway).lookup("DEPOSIT");
        replies.addAll(List.of(payment("BALANCE", 0), payment("BALANCE", 70000), LOST));
        var result = service.cancel(91, 9001);
        assertThat(keys).isEmpty();
        assertThat(calls).containsExactly("BALANCE", "DEPOSIT");
        assertThat(result.cardCancellations().getFirst().status().name()).isEqualTo("CHECK_REQUIRED");
        assertThat(result.cardCancellations().getLast().status().name()).isEqualTo("PENDING");
        assertThat(result.status()).isEqualTo(RefundStatus.PENDING);
        assertThat(result.cardCancellations().getFirst().resultCode())
                .isEqualTo(lost ? "NO_RESPONSE" : "CARD_PARTIAL_CANCEL_UNAVAILABLE");
        assertThat(db.queryForObject("select count(requested_at) from card_cancellation", Integer.class)).isZero();
    }

    @Test
    @DisplayName("예약금 취소가 이미 성공했으면 부분취소 불가 응답이어도 잔금만 보내고 환불을 완료한다")
    void partialAlreadyDone() {
        replies.addAll(List.of(payment("BALANCE", 0), payment("DEPOSIT", 20000, false), payment("BALANCE", 70000)));
        assertThat(service.cancel(91, 9001).status()).isEqualTo(RefundStatus.DONE);
        assertThat(calls).containsExactly("BALANCE", "DEPOSIT", "BALANCE70000");
    }

    @ParameterizedTest
    @WithLoginAdmin
    @ValueSource(ints = {10000, 30000})
    @DisplayName("9만원 환불에 8만원이나 10만원을 배분하면 업체를 부르지 않고 환불과 결제상태를 유지한다")
    void wrongTotal(int amount) throws Exception {
        db.update("update card_cancellation set amount=? where payment_id=81", amount);
        replies.addAll(List.of(payment("BALANCE", 0), payment("BALANCE", 70000),
                payment("DEPOSIT", 0), payment("DEPOSIT", amount)));
        var result = send();
        assertThat(calls).isEmpty();
        result.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));
        assertThat(db.queryForObject("select status from refund where id=91", String.class)).isEqualTo("PENDING");
        assertThat(db.queryForObject("select payment_status from reservation where id=7101", String.class))
                .isEqualTo("REFUND_PENDING");
        assertThat(db.queryForObject("select count(started_at) from card_cancellation", Integer.class)).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("7만원과 2만원을 차례로 취소하고 두 번째 응답을 잃으면 조회로만 완료해 이력을 한 번 남긴다")
    void recover(CapturedOutput output) throws Exception {
        replies.addAll(List.of(payment("BALANCE", 0), payment("DEPOSIT", 0), payment("BALANCE", 70000), payment("DEPOSIT", 0),
                LOST, payment("DEPOSIT", 20000)));
        send().andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUND_PENDING"));
        var body = send().andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED")).andReturn().getResponse().getContentAsString();
        assertThat(body + output.getAll()).doesNotContain("tx-marker");
        assertThat(calls).containsExactly("BALANCE", "DEPOSIT", "BALANCE70000", "DEPOSIT", "DEPOSIT20000", "DEPOSIT");
        assertThat(db.queryForList("select from_value||to_value from reservation_status_history where reservation_id=7101",
                String.class)).containsExactly("REFUND_PENDINGREFUNDED");
        send().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_INVALID_STATUS"));
    }

    @Test
    @DisplayName("거절하면 새 키, 그 답이 없으면 같은 키로 보낸다. 잔액이나 취소 금액이 다르면 다시 보내지 않는다")
    void retry() {
        var before = payment("BALANCE", 0);
        var partial = payment("DEPOSIT", 0);
        replies.addAll(List.of(before, partial, new Failure(FailureType.FAILED, "NOT_CANCELABLE_AMOUNT"),
                before, partial, LOST, before, partial, LOST, payment("BALANCE", 20000)));
        for (int i = 0; i < 4; i++) {
            assertThat(service.cancel(91, 9001).status()).isEqualTo(RefundStatus.PENDING);
            clock.advance(Duration.ofMinutes(6));
        }
        assertThat(keys).hasSize(3);
        assertThat(keys.getFirst()).isNotEqualTo(keys.get(1));
        assertThat(keys.getLast()).isEqualTo(keys.get(1));
        assertThat(db.queryForObject("select result_code from card_cancellation where payment_id=82", String.class))
                .isEqualTo("RESULT_MISMATCH");
    }

    @Test
    @DisplayName("등록 후 16일에도 첫 취소는 보낸다. 첫 조회 실패는 기한을 시작하지 않고 요청 후 16일에는 조회만 한다")
    void deadline() {
        clock.advance(Duration.ofDays(16));
        replies.addAll(List.of(LOST, payment("BALANCE", 0), payment("DEPOSIT", 0), LOST, payment("BALANCE", 0)));
        service.cancel(91, 9001);
        assertThat(db.queryForObject("select count(requested_at) from card_cancellation", Integer.class)).isZero();
        service.cancel(91, 9001);
        clock.advance(Duration.ofDays(16));
        service.cancel(91, 9001);
        assertThat(calls).containsExactly("BALANCE", "BALANCE", "DEPOSIT", "BALANCE70000", "BALANCE");
    }

    @Test
    @DisplayName("처리 중 겹친 요청은 5분부터 이어받고 늦은 응답으로 완료 관리자와 시각이 바뀌지 않는다")
    void takeover() throws Exception {
        var first = new CompletableFuture<Result>();
        var called = new CompletableFuture<Boolean>();
        org.mockito.Mockito.doAnswer(i -> {
            called.complete(isActualTransactionActive());
            return first.get(30, TimeUnit.SECONDS);
        }).when(gateway).lookup("BALANCE");
        var late = CompletableFuture.supplyAsync(() -> service.cancel(91, 9001));
        assertThat(called.get(10, TimeUnit.SECONDS)).isFalse();
        clock.advance(Duration.ofSeconds(299));
        assertThat(service.cancel(91, 9002).cardCancellations().getFirst().status().name()).isEqualTo("PROCESSING");
        clock.advance(Duration.ofSeconds(1));
        org.mockito.Mockito.doReturn(payment("BALANCE", 70000)).when(gateway).lookup("BALANCE");
        replies.add(payment("DEPOSIT", 20000));
        var complete = service.cancel(91, 9002);
        clock.advance(Duration.ofSeconds(1));
        first.complete(payment("BALANCE", 0));
        assertThat(late.get(10, TimeUnit.SECONDS)).isEqualTo(complete);
        assertThat(db.queryForObject("select processed_by from refund where id=91", Long.class)).isEqualTo(9002);
        assertThat(keys).isEmpty();
    }

    @Test
    @DisplayName("비회원과 회원은 관리자 취소를 요청할 수 없다")
    void unauthorized() throws Exception {
        send().andExpect(status().isUnauthorized());
        mvc.perform(withCsrf(mvc, post(URL, 91)).with(user("member").roles("MEMBER")))
                .andExpect(status().isForbidden());
        assertThat(db.queryForObject("select count(started_at) from card_cancellation", Integer.class)).isZero();
        assertThat(calls).isEmpty();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("CSRF 누락·없는 환불·키 없음·무통장 환불은 거절하고 취소를 시작하지 않는다")
    void invalid() throws Exception {
        mvc.perform(post(URL, 91)).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post(URL, 92))).andExpect(status().isNotFound());
        when(gateway.isAvailable()).thenReturn(false);
        send().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("CARD_PAYMENT_UNAVAILABLE"));
        db.update("update reservation set payment_method='BANK_TRANSFER' where id=7101");
        send().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_METHOD_MISMATCH"));
        assertThat(db.queryForObject("select count(started_at) from card_cancellation", Integer.class)).isZero();
        assertThat(calls).isEmpty();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("배분이 비어 있으면 환불 완료를 막고 업체를 부르지 않는다")
    void noRows() throws Exception {
        db.update("delete from card_cancellation where refund_id=91");
        send().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));
        assertThat(calls).isEmpty();
        assertThat(db.queryForObject("select status from refund where id=91", String.class)).isEqualTo("PENDING");
    }

    @Test
    @WithLoginAdmin
    @DisplayName("이미 완료한 취소만 있어도 합계가 다르면 환불을 완료하지 않는다")
    void allDoneWrongTotal() throws Exception {
        db.update("update card_cancellation set status='DONE', amount=amount-1, started_at=now(), canceled_at=now(), "
                + "transaction_key='tx-'||id, processed_by=9001 where refund_id=91");
        send().andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));
        assertThat(calls).isEmpty();
        assertThat(db.queryForObject("select status from refund where id=91", String.class)).isEqualTo("PENDING");
        assertThat(db.queryForObject("select count(*) from reservation_status_history where reservation_id=7101",
                Integer.class)).isZero();
    }

    @Test
    @DisplayName("앞선 잔금 취소 응답을 잃어도 조회에서 찾은 예약금 취소는 바로 저장한다")
    void recoverEvenWhenBalanceFails() {
        replies.addAll(List.of(payment("BALANCE", 0), payment("DEPOSIT", 20000, false), LOST));
        var result = service.cancel(91, 9001);
        assertThat(result.status()).isEqualTo(RefundStatus.PENDING);
        assertThat(result.cardCancellations().getLast().status().name()).isEqualTo("DONE");
        replies.add(payment("BALANCE", 70000));
        assertThat(service.cancel(91, 9002).status()).isEqualTo(RefundStatus.DONE);
        assertThat(calls).containsExactly("BALANCE", "DEPOSIT", "BALANCE70000", "BALANCE");
    }

    @Test
    @DisplayName("예약금 취소 거래번호가 다른 환불에 쓰였으면 잔금도 취소하지 않는다")
    void duplicateTransactionBlocksAll() {
        db.update("update reservation set payment_method='CARD' where id=7105");
        db.update("""
                insert into card_payment_attempt (id,reservation_id,order_id,payment_type,amount,due_at,expires_at,
                    status,payment_key,request_id,confirm_started_at,approved_at)
                values (83,7105,'OTHER','DEPOSIT',20000,now(),now(),'APPROVED','OTHER',gen_random_uuid(),now(),now())
                """);
        db.update("""
                insert into payment (id,reservation_id,payment_type,method,amount,paid_at,pg_tid,card_payment_attempt_id)
                values (83,7105,'DEPOSIT','CARD',20000,now(),'OTHER',83)
                """);
        db.update("insert into refund (id,reservation_id,reason_type,paid_total,cancel_fee,refund_amount,status) "
                + "values (92,7105,'CUSTOMER',20000,0,20000,'PENDING')");
        db.update("""
                insert into card_cancellation (refund_id,payment_id,amount,status,request_id,started_at,
                                               transaction_key,canceled_at,processed_by)
                values (92,83,20000,'DONE',gen_random_uuid(),now(),'tx-marker-DEPOSIT',now(),9002)
                """);
        replies.addAll(List.of(payment("BALANCE", 0), payment("DEPOSIT", 20000, false), payment("BALANCE", 70000)));
        var result = service.cancel(91, 9001);
        assertThat(keys).isEmpty();
        assertThat(calls).containsExactly("BALANCE", "DEPOSIT");
        assertThat(result.status()).isEqualTo(RefundStatus.PENDING);
        assertThat(result.cardCancellations().getFirst().resultCode()).isEqualTo("RESULT_MISMATCH");
    }
}
