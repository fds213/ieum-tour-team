package com.ieumtour.reservation;

import static org.hamcrest.Matchers.aMapWithSize;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.dto.AdminPaymentRequest;
import com.ieumtour.reservation.entity.Payment;
import com.ieumtour.reservation.repository.ReservationRepository;
import com.ieumtour.reservation.service.AdminPaymentService;
import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationDetailPaymentApiTest {

    @Autowired MockMvc mvc;
    @Autowired ReservationAccessStore access;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminPaymentService payments;
    @Autowired PlatformTransactionManager transactions;
    @MockitoSpyBean ReservationRepository reservations;

    @Test
    @DisplayName("다른 예약의 토큰이면 입금 내역을 읽기 전에 403으로 거절한다")
    void verifiesBeforeReadingPayments() throws Exception {
        detail(access.issue(7102).token()).andExpect(status().isForbidden());
        verify(reservations, never()).findCustomerPayments(anyLong());
    }

    @Test
    @DisplayName("입금한 순으로 세 항목만 보내고 정정한 입금과 다른 예약은 제외하며 추가요금은 받은 돈에만 센다")
    void readsActivePayments() throws Exception {
        prepareDeposit();
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at, voided_at, void_reason)
                values (7101, 'BALANCE', 'BANK_TRANSFER', 70000, '2026-12-02 11:00+09', '2026-12-02 12:00+09', '중복'),
                       (7102, 'FULL', 'BANK_TRANSFER', 330000, '2026-12-02 12:00+09', null, null)
                """);
        detail(access.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paidAmount").value(35000))
                .andExpect(jsonPath("$.data.payments[*].paymentType", contains("DEPOSIT", "EXTRA")))
                .andExpect(jsonPath("$.data.payments[*].amount", contains(30000, 5000)))
                .andExpect(jsonPath("$.data.payments[*].paidAt", contains(
                        "2026-12-02T09:00:00+09:00", "2026-12-02T10:00:00+09:00")))
                .andExpect(jsonPath("$.data.payments[0]", aMapWithSize(3)))
                .andExpect(jsonPath("$.data.payments[1]", aMapWithSize(3)))
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value("BALANCE"))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(70000))
                .andExpect(jsonPath("$.data.nextPayment.dueAt").value("2026-12-05T23:59:59+09:00"));
    }

    @Test
    @DisplayName("예약금에 잔금 일부를 추가 등록하면 두 입금을 합산하고 같은 시각의 내역은 입금 번호순으로 보인다")
    void addsPartialBalance() throws Exception {
        prepareDeposit();
        register(Payment.Type.BALANCE, 20000);
        detail(access.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payments[*].paymentType", contains("DEPOSIT", "BALANCE", "EXTRA")))
                .andExpect(jsonPath("$.data.paidAmount").value(55000))
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value("BALANCE"))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(50000));
    }

    @Test
    @DisplayName("전액 방식으로 신청한 확정 예약에 일부만 입금하면 잔금 기한은 첫 입금 기한이다")
    void usesFirstDeadlineForFullPlan() throws Exception {
        jdbc.update("update reservation set status = 'CONFIRMED', total_amount = 100000, deposit_amount = 30000 where id = 7101");
        register(Payment.Type.FULL, 40000);
        detail(access.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.payments[*].paymentType", contains("FULL")))
                .andExpect(jsonPath("$.data.paidAmount").value(40000))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(60000))
                .andExpect(jsonPath("$.data.nextPayment.dueAt").value("2026-12-03T23:59:59+09:00"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 100000, 100001})
    @DisplayName("예약금입금이어도 추가요금만 남았거나 잔금이 0원 이하면 안내하지 않는다")
    void omitsInvalidBalance(int regular) throws Exception {
        prepareDeposit();
        if (regular == 0) {
            jdbc.update("update payment set voided_at = now() where id = 8102");
        } else {
            jdbc.update("update payment set amount = ? where id = 8102", regular);
        }
        detail(access.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paidAmount").value(regular + 5000))
                .andExpect(jsonPath("$.data.nextPayment").value(nullValue()));
    }

    @ParameterizedTest
    @CsvSource({"REQUESTED,PAID", "CONFIRMED,REFUND_PENDING", "CONFIRMED,REFUNDED",
            "CANCEL_REQUESTED,DEPOSIT_PAID", "CANCELLED,DEPOSIT_PAID", "REJECTED,UNPAID", "COMPLETED,UNPAID"})
    @DisplayName("결제완료·환불 상태이거나 접수·확정 이외의 예약이면 다음 입금을 안내하지 않는다")
    void omitsNextPayment(String status, String paymentStatus) throws Exception {
        prepareDeposit();
        jdbc.update("update reservation set status = ?, payment_status = ? where id = 7101", status, paymentStatus);
        detail(access.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nextPayment").value(nullValue()));
    }

    @Test
    @DisplayName("예약을 읽은 직후 관리자가 예약금을 정정하면 다음 조회부터 추가요금만 남고 첫 입금 안내로 돌아간다")
    void readsOneSnapshot() throws Exception {
        prepareDeposit();
        String token = access.issue(7101).token();
        doAnswer(call -> {
            Object reservation = call.callRealMethod();
            var other = new TransactionTemplate(transactions);
            other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            other.executeWithoutResult(tx -> payments.voidPayment(7101, 8102, "중복", 9001));
            return reservation;
        }).doCallRealMethod().when(reservations).findDetail(7101);

        detail(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.payments[*].amount", contains(30000, 5000)))
                .andExpect(jsonPath("$.data.paidAmount").value(35000))
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value("BALANCE"))
                .andExpect(jsonPath("$.data.nextPayment.dueAt").value("2026-12-05T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(70000));

        detail(token)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.payments[*].paymentType", contains("EXTRA")))
                .andExpect(jsonPath("$.data.paidAmount").value(5000))
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value("DEPOSIT"))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(30000));
    }

    /** 관리자가 입금을 등록해 결제상태를 함께 갱신한다. */
    private void register(Payment.Type type, int amount) {
        payments.register(7101, new AdminPaymentRequest.Register(type, BigDecimal.valueOf(amount),
                "입금자", OffsetDateTime.parse("2026-12-02T10:00:00+09:00"), UUID.randomUUID()), 9001);
    }

    /** 총액 10만 원인 예약에 추가요금과 예약금을 입금 시각 역순으로 넣는다. */
    private void prepareDeposit() {
        jdbc.update("""
                update reservation set total_amount = 100000, deposit_amount = 30000, payment_plan = 'DEPOSIT',
                    payment_status = 'DEPOSIT_PAID', balance_due_at = '2026-12-05 23:59:59+09' where id = 7101
                """);
        jdbc.update("""
                insert into payment (id, reservation_id, payment_type, method, amount, paid_at, depositor_name, recorded_by)
                values (8101, 7101, 'EXTRA', 'BANK_TRANSFER', 5000, '2026-12-02 10:00+09', '입금자', 9001),
                       (8102, 7101, 'DEPOSIT', 'BANK_TRANSFER', 30000, '2026-12-02 09:00+09', '입금자', 9001)
                """);
    }

    /** 신청 완료와 예약 상세에서 쓰는 고객 API를 호출한다. */
    private ResultActions detail(String token) throws Exception {
        return mvc.perform(get("/api/reservations/IE-261201-TESTAA").header("X-Reservation-Token", token));
    }
}
