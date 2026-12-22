package com.ieumtour.reservation.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.aMapWithSize;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.dto.AdminDepartureCancelRequest;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.service.AdminDepartureService;
import com.ieumtour.reservation.dto.AdminRefundCreateResult;
import com.ieumtour.reservation.dto.AdminRefundRequest;
import com.ieumtour.reservation.entity.PaymentStatus;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.repository.CardCancellationRepository;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class CardCancellationAllocationTest {
    private static final AdminDepartureCancelRequest CANCEL =
            new AdminDepartureCancelRequest(DepartureStatus.OPEN, ReasonType.AGENCY, "2026-12-10");

    @Autowired AdminRefundService refunds;
    @Autowired AdminCardRefundService registration;
    private String depositKey;
    @Autowired AdminDepartureService departures;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @MockitoBean CardPaymentGateway gateway;
    @MockitoSpyBean CardCancellationRepository cancellations;

    /** 입금 번호가 작은 잔금이 더 늦게 승인됐다. 번호만 보고 배분하면 예약금부터 쓰게 된다. */
    @BeforeEach
    void prepare() {
        jdbc.update("""
                update reservation set payment_method = 'CARD', payment_plan = 'DEPOSIT', total_amount = 100000,
                    deposit_amount = 30000, balance_due_at = '2026-12-06 18:00+09', payment_status = 'PAID'
                where id = 7101
                """);
        jdbc.update("update reservation set payment_status = 'UNPAID' where id = 7103");
        card(7101, 82, "DEPOSIT", 30_000, 9);
        card(7101, 81, "BALANCE", 70_000, 10);
    }

    /** 부분취소 두 경우만 예약금을 한 번 조회한다. 취소 요청은 어느 경우에도 없다. */
    @AfterEach
    void verifyGateway() {
        if (depositKey == null) {
            verifyNoInteractions(gateway);
            return;
        }
        verify(gateway).isAvailable();
        verify(gateway).lookup(depositKey);
        verifyNoMoreInteractions(gateway);
    }

    @Test
    @DisplayName("수수료 1만원이면 잔금 전액과 예약금 2만원만 대기로 남기고 건마다 재시도 키를 만든다")
    void newestFirst() {
        var refund = partialRefund(100_000, 10_000);
        assertThat(refund.refundAmount()).isEqualTo(90_000);
        assertThat(refund.paymentStatus()).isEqualTo(PaymentStatus.REFUND_PENDING);
        assertThat(parts()).containsExactly("81:70000", "82:20000");
        assertThat(jdbc.queryForObject("""
                select count(distinct request_id) from card_cancellation
                where refund_id = ? and status = 'PENDING' and created_by = 9001 and updated_by = 9001
                """, Integer.class, refund.id())).isEqualTo(2);
    }

    @Test
    @DisplayName("승인 시각이 같으면 입금 번호가 큰 것부터 채우고 0원은 만들지 않는다")
    void equalTime() {
        jdbc.update("update payment set paid_at = '2026-12-01 09:00+09' where id = 81");
        create(100_000, 70_000);
        assertThat(parts()).containsExactly("82:30000");
    }

    @Test
    @DisplayName("수수료 전액이면 환불과 취소 건이 없고 완납 상태를 유지한다")
    void zeroRefund() {
        assertThat(create(100_000, 100_000).id()).isNull();
        assertThat(jdbc.queryForObject("select payment_status from reservation where id = 7101", String.class))
                .isEqualTo("PAID");
        assertNoRefund();
    }

    @Test
    @DisplayName("더 최근의 다른 예약 카드와 같은 예약의 무통장 입금은 취소 대상이 아니다")
    void onlyThisReservationAndCard() {
        anotherReservation();
        bankPayment();
        partialRefund(105_000, 15_000);
        assertThat(parts()).containsExactly("81:70000", "82:20000");
    }

    @Test
    @DisplayName("카드 입금 합계가 모자라면 직접 취소와 좌석 반환도 되돌린다")
    void insufficientCardAmount() {
        bankPayment();
        assertThatThrownBy(() -> create(105_000, 0)).isInstanceOf(IllegalStateException.class);
        assertRolledBack();
    }

    @Test
    @DisplayName("다른 환불에 이미 배정한 카드 입금을 두 번 취소하지 않는다")
    void alreadyAllocated() {
        jdbc.update("""
                insert into refund (id, reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status)
                values (91, 7101, 'CUSTOMER', 100000, 30000, 70000, 'PENDING')
                """);
        jdbc.update("""
                insert into card_cancellation (refund_id, payment_id, amount, status, request_id)
                values (91, 81, 70000, 'PENDING', gen_random_uuid())
                """);
        assertThatThrownBy(() -> create(100_000, 0)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForList("select id from refund", Long.class)).containsExactly(91L);
        assertThat(parts()).containsExactly("81:70000");
    }

    @Test
    @DisplayName("행사취소는 각 승인 전액을 환불하고 미입금 예약에는 환불이 없다")
    void fullDepartureRefund() {
        assertThat(departures.cancel(1011, CANCEL, 9001).pendingRefundCount()).isOne();
        assertThat(jdbc.queryForList("select refund_amount from refund", Long.class)).containsExactly(100_000L);
        assertThat(parts()).containsExactly("81:70000", "82:30000");
    }

    @Test
    @DisplayName("두 번째 취소 건 저장이 실패하면 앞의 취소 건과 환불·예약·출발건까지 모두 되돌린다")
    void secondSaveFails() {
        doThrow(new IllegalStateException("저장 실패")).when(cancellations).save(argThat(c -> c.getPaymentId() == 82));
        assertThatThrownBy(() -> departures.cancel(1011, CANCEL, 9001)).hasMessage("저장 실패");
        verify(cancellations).save(argThat(c -> c.getPaymentId() == 81));
        assertRolledBack();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("한 쪽의 카드 취소를 한 번에 읽어 환불별 승인 역순으로 표시하고 정확히 5분부터 확인 필요로 보낸다")
    void list() throws Exception {
        anotherReservation();
        jdbc.update("update reservation set payment_status = 'PAID' where id = 7103");
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (7103, 'FULL', 'BANK_TRANSFER', 450000, '2026-12-01 11:00+09')
                """);
        departures.cancel(1011, CANCEL, 9001);
        jdbc.update("""
                update card_cancellation set status = 'PROCESSING', result_code = 'NO_RESPONSE', started_at = case payment_id
                    when 81 then timestamptz '2026-12-01 11:55:00+09'
                    else timestamptz '2026-12-01 11:55:00.000001+09' end
                """);
        jdbc.update("""
                update card_cancellation set status = 'DONE', processed_by = 9001, result_code = null,
                    transaction_key = gen_random_uuid(),
                    canceled_at = '2026-12-01 11:59:00+09' where payment_id = 83
                """);
        String first = "$.data.content[0].cardCancellations";
        String otherCard = "$.data.content[2].cardCancellations";
        mvc.perform(get("/api/admin/refunds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].paymentMethod").value("CARD"))
                .andExpect(jsonPath("$.data.content[0]", aMapWithSize(11)))
                .andExpect(jsonPath(first + ".length()").value(2))
                .andExpect(jsonPath(first + "[0].paymentType").value("BALANCE"))
                .andExpect(jsonPath(first + "[0].amount").value(70_000))
                .andExpect(jsonPath(first + "[0].status").value("CHECK_REQUIRED"))
                .andExpect(jsonPath(first + "[0].resultCode").value("NO_RESPONSE"))
                .andExpect(jsonPath(first + "[1].paymentType").value("DEPOSIT"))
                .andExpect(jsonPath(first + "[1].status").value("PROCESSING"))
                .andExpect(jsonPath("$.data.content[1].paymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.content[1].cardCancellations").isEmpty())
                .andExpect(jsonPath(otherCard + ".length()").value(1))
                .andExpect(jsonPath(otherCard + "[0]", aMapWithSize(5)))
                .andExpect(jsonPath(otherCard + "[0].paymentType").value("FULL"))
                .andExpect(jsonPath(otherCard + "[0].amount").value(450_000))
                .andExpect(jsonPath(otherCard + "[0].status").value("DONE"))
                .andExpect(jsonPath(otherCard + "[0].canceledAt").value("2026-12-01T11:59:00+09:00"))
                .andExpect(jsonPath(otherCard + "[0].resultCode").hasJsonPath())
                .andExpect(jsonPath("$..paymentKey").doesNotExist())
                .andExpect(jsonPath("$..transactionKey").doesNotExist())
                .andExpect(jsonPath("$..pgTid").doesNotExist());
        verify(cancellations).findList(anyList());
        assertThat(jdbc.queryForObject("select status from card_cancellation where payment_id = 81", String.class))
                .isEqualTo("PROCESSING");
    }

    /** 입금 82번의 승인만 부분취소할 수 있게 한다. */
    private AdminRefundCreateResult partialRefund(long total, long fee) {
        depositKey = jdbc.queryForObject("select pg_tid from payment where id = 82", String.class);
        String orderId = jdbc.queryForObject("select order_id from card_payment_attempt where id = 82", String.class);
        when(gateway.isAvailable()).thenReturn(true);
        when(gateway.lookup(depositKey)).thenReturn(new CardPaymentGateway.Payment(orderId, depositKey, "KRW",
                30_000, 30_000, "카드", false, "DONE", Instant.parse("2026-12-01T00:00:00Z"), true, List.of()));
        return registration.create(7101, request(total, fee), 9001);
    }

    /** 부분취소가 없는 기존 등록 경로를 호출한다. */
    private AdminRefundCreateResult create(long total, long fee) {
        return refunds.create(7101, request(total, fee), 9001);
    }

    /** 직접 취소에 화면에서 본 금액과 수수료를 넘긴다. */
    private AdminRefundRequest.Create request(long total, long fee) {
        return new AdminRefundRequest.Create(ReservationStatus.REQUESTED,
                ReservationStatus.CANCELLED, ReasonType.CUSTOMER, "고객 요청", BigDecimal.valueOf(total),
                BigDecimal.valueOf(fee));
    }

    /** 다른 예약에서 더 늦게 승인한 카드 입금을 넣는다. */
    private void anotherReservation() {
        jdbc.update("update reservation set payment_method = 'CARD', payment_status = 'PAID' where id = 7105");
        card(7105, 83, "FULL", 450_000, 11);
    }

    /** 승인 주문과 입금에 같은 결제 식별값을 쓴다. */
    private void card(long reservationId, long id, String type, long amount, int hour) {
        jdbc.update("""
                insert into card_payment_attempt (id, reservation_id, order_id, payment_type, amount, due_at,
                    expires_at, status, payment_key, request_id, confirm_started_at, approved_at)
                values (?, ?, gen_random_uuid(), ?, ?, now(), now(), 'APPROVED', gen_random_uuid(), gen_random_uuid(),
                    now(), timestamptz '2026-12-01 00:00+09' + ? * interval '1 hour')
                """, id, reservationId, type, amount, hour);
        jdbc.update("""
                insert into payment (id, reservation_id, payment_type, method, amount, paid_at, pg_tid, card_payment_attempt_id)
                select id, reservation_id, payment_type, 'CARD', amount, approved_at, payment_key, id
                from card_payment_attempt where id = ?
                """, id);
    }

    /** 수단이 섞인 잘못된 자료에서도 무통장 입금을 카드로 취소하지 않아야 한다. */
    private void bankPayment() {
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (7101, 'FULL', 'BANK_TRANSFER', 5000, '2026-12-01 11:30+09')
                """);
    }

    /** 저장된 순서대로 어느 입금에서 얼마를 취소할지 읽는다. */
    private List<String> parts() {
        return jdbc.queryForList("select payment_id || ':' || amount from card_cancellation order by id", String.class);
    }

    /** 취소 도중 실패하면 출발건·예약·좌석·이력도 그대로다. */
    private void assertRolledBack() {
        assertNoRefund();
        assertThat(jdbc.queryForMap("select status, reserved_pax from travel_departure where id = 1011"))
                .containsEntry("status", "OPEN").containsEntry("reserved_pax", 5);
        assertThat(jdbc.queryForObject("select status from reservation where id = 7101", String.class))
                .isEqualTo("REQUESTED");
        assertThat(jdbc.queryForList("select id from reservation_status_history")).isEmpty();
    }

    /** 환불과 카드 취소 기록이 모두 비었다. */
    private void assertNoRefund() {
        assertThat(jdbc.queryForList("select id from refund")).isEmpty();
        assertThat(parts()).isEmpty();
    }
}
