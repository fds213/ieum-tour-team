package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.service.ReservationService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** A-35 환불 API 세 개(직접 취소·거절과 환불 등록, 이체 완료 기록, 목록). */
@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@Sql("/reservation/list-fixtures.sql")
// 예약 7101(인원 3)은 출발건 1011, 7102(인원 1)는 출발건 1051에 있다 — 푼 만큼 줄어드는지 보려고 예약 인원만큼 채워 둔다
@Sql(statements = {"update travel_departure set reserved_pax = 3 where id = 1011",
        "update travel_departure set reserved_pax = 1 where id = 1051"})
@Sql(statements = {"delete from refund", "delete from payment", "delete from reservation_status_history",
        "delete from reservation_traveler", "delete from reservation"}, executionPhase = AFTER_TEST_METHOD)
class AdminRefundApiTest {

    private static final long REQUESTED_ID = 7101; // REQUESTED·UNPAID, 인원 3, 출발건 1011
    private static final long CONFIRMED_ID = 7102; // CONFIRMED·DEPOSIT_PAID, 인원 1, 출발건 1051
    private static final long CANCEL_REQUESTED_ID = 7103;
    private static final long CANCELLED_ID = 7104;
    private static final String CREATE_URL = "/api/admin/reservations/{id}/refunds";
    private static final String COMPLETE_URL = "/api/admin/refunds/{id}";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired DataSource dataSource;
    @Autowired ReservationService reservationService;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    @WithLoginAdmin
    @DisplayName("받은 돈이 양수면 예약상태·이력·좌석을 바꾸고 대기 환불 한 건을 만들며 결제상태가 환불대기가 된다")
    void positiveRefundCancelsAndCreatesPendingRefund() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);

        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 5_000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.reservationId").value(CONFIRMED_ID))
                .andExpect(jsonPath("$.data.reservationStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUND_PENDING"))
                .andExpect(jsonPath("$.data.refundAmount").value(30_000));

        assertThat(jdbc.queryForMap("""
                select reason_type, paid_total, cancel_fee, refund_amount, status, created_by, refunded_at, refund_account
                from refund where reservation_id = ?
                """, CONFIRMED_ID)).containsEntry("reason_type", "CUSTOMER").containsEntry("paid_total", 35_000L)
                .containsEntry("cancel_fee", 5_000L).containsEntry("refund_amount", 30_000L)
                .containsEntry("status", "PENDING").containsEntry("created_by", 9001L)
                .containsEntry("refunded_at", null).containsEntry("refund_account", null);
        assertThat(reservationRow(CONFIRMED_ID)).containsEntry("status", "CANCELLED")
                .containsEntry("payment_status", "REFUND_PENDING");
        assertThat(history(CONFIRMED_ID)).containsExactly(
                "STATUS:CONFIRMED:CANCELLED:9001:담당자 확인",
                "PAYMENT_STATUS:DEPOSIT_PAID:REFUND_PENDING:9001:담당자 확인");
        assertThat(reservedPax(1051)).isEqualTo(0);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("수수료가 받은 돈과 같아 환불액이 0원이면 환불 행·결제상태 이력 없이 예약상태·좌석만 처리한다")
    void zeroRefundOnlyChangesStatusAndSeats() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);

        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 35_000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").isEmpty())
                .andExpect(jsonPath("$.data.status").isEmpty())
                .andExpect(jsonPath("$.data.reservationStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.refundAmount").value(0));

        assertThat(refundCount(CONFIRMED_ID)).isZero();
        assertThat(history(CONFIRMED_ID)).containsExactly("STATUS:CONFIRMED:CANCELLED:9001:담당자 확인");
        assertThat(reservedPax(1051)).isEqualTo(0);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("유아가 좌석을 잡지 않는 설정이면 성인·아동만 풀고 같은 출발건 다른 예약의 좌석은 그대로 둔다")
    void infantNotOccupyingSeatReleasesOnlyAdultsAndChildren() throws Exception {
        jdbc.update("update travel_departure set reserved_pax = 7 where id = 1011"); // 이 예약 2 + 다른 예약 5
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false')");
        try {
            pay(REQUESTED_ID, "EXTRA", 5_000); // 7101: 성인 2·유아 1

            send(create(REQUESTED_ID, "REQUESTED", "REJECTED", "ETC", 5_000, 0)).andExpect(status().isOk());

            assertThat(reservedPax(1011)).isEqualTo(5);
        } finally {
            jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        }
    }

    @Test
    @DisplayName("changeForRefund를 직접 불러도 이미 취소된 예약이나 잘못된 fromStatus는 예외로 멈추고 좌석·이력이 그대로다")
    void changeForRefundChecksTransitionItself() throws Exception {
        // 이미 취소된 예약(7104, 출발건 1011): 같은 상태라도 허용 전이가 아니다
        assertThatThrownBy(() -> callChangeForRefund(CANCELLED_ID, ReservationStatus.CANCELLED, ReservationStatus.CANCELLED))
                .isInstanceOf(BusinessException.class).hasMessageContaining("상태");
        assertThat(reservedPax(1011)).isEqualTo(3);
        assertThat(history(CANCELLED_ID)).isEmpty();
        assertThat(reservationRow(CANCELLED_ID)).containsEntry("status", "CANCELLED");

        // 확정 예약(7102)인데 화면이 본 상태가 예약접수였다
        assertThatThrownBy(() -> callChangeForRefund(CONFIRMED_ID, ReservationStatus.REQUESTED, ReservationStatus.CANCELLED))
                .isInstanceOf(BusinessException.class);
        // 허용되지 않은 전이: 확정 → 거절
        assertThatThrownBy(() -> callChangeForRefund(CONFIRMED_ID, ReservationStatus.CONFIRMED, ReservationStatus.REJECTED))
                .isInstanceOf(BusinessException.class);
        assertThat(reservedPax(1051)).isEqualTo(1);
        assertThat(history(CONFIRMED_ID)).isEmpty();
        assertThat(reservationRow(CONFIRMED_ID)).containsEntry("status", "CONFIRMED");
    }

    @Test
    @WithLoginAdmin
    @DisplayName("CSRF 토큰 없이 환불 API를 부르면 403이고 아무것도 바뀌지 않는다")
    void missingCsrfIsRejected() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);

        mockMvc.perform(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 0))
                .andExpect(status().isForbidden());
        mockMvc.perform(complete(1, "PENDING", "DONE", "예시은행", "123456", "홍길동"))
                .andExpect(status().isForbidden());
        assertNothingChanged(CONFIRMED_ID, "CONFIRMED", "DEPOSIT_PAID", 1051, 1);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("추가요금만 받은 입금대기 예약을 거절해도 받은 돈 전액이 환불대기가 되고, 정정한 입금은 뺀다")
    void extraOnlyRejectRefundsEverythingExceptVoided() throws Exception {
        pay(REQUESTED_ID, "EXTRA", 5_000);
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at, voided_at, voided_by, void_reason)
                values (?, 'DEPOSIT', 'BANK_TRANSFER', 90000, now(), now(), 9001, '중복')
                """, REQUESTED_ID);

        send(create(REQUESTED_ID, "REQUESTED", "REJECTED", "ETC", 5_000, 0))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUND_PENDING"))
                .andExpect(jsonPath("$.data.refundAmount").value(5_000));

        assertThat(reservationRow(REQUESTED_ID)).containsEntry("status", "REJECTED");
        assertThat(reservedPax(1011)).isEqualTo(0); // 인원 3을 한 번에 풀었다
        assertThat(history(REQUESTED_ID)).hasSize(2);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("받은 돈이 화면이 본 값과 다르거나 모두 정정돼 0원이면 409 REFUND_AMOUNT_CHANGED이고 아무것도 바꾸지 않는다")
    void changedPaidTotalIsConflict() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 20_000);

        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 30_000))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));
        send(create(REQUESTED_ID, "REQUESTED", "CANCELLED", "CUSTOMER", 1_000, 0))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));

        assertNothingChanged(CONFIRMED_ID, "CONFIRMED", "DEPOSIT_PAID", 1051, 1);
        assertNothingChanged(REQUESTED_ID, "REQUESTED", "UNPAID", 1011, 3);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("금액·수수료 확인이 좌석 반환보다 먼저다 — 좌석을 풀 수 없는 상황에서도 어긋난 요청은 REFUND_AMOUNT_CHANGED·400이고 상태·좌석이 그대로다")
    void amountChecksComeBeforeSeatRelease() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 20_000);
        jdbc.update("update travel_departure set reserved_pax = 0 where id = 1051"); // 풀면 IllegalStateException 이 나는 상태

        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 0))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_AMOUNT_CHANGED"));
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 20_000, 30_000)).andExpect(invalidInput("cancelFee"));

        assertNothingChanged(CONFIRMED_ID, "CONFIRMED", "DEPOSIT_PAID", 1051, 0);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("허용되지 않은 전이와 화면이 본 상태와 다른 요청은 409 RESERVATION_INVALID_STATUS이고 아무것도 바꾸지 않는다")
    void invalidTransitionsAreRejected() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);
        pay(CANCEL_REQUESTED_ID, "FULL", 450_000);
        pay(CANCELLED_ID, "EXTRA", 5_000);

        // 확정 → 거절, 목표가 취소·거절이 아님, 화면이 본 상태와 다름, 취소요청·이미 취소된 예약
        send(create(CONFIRMED_ID, "CONFIRMED", "REJECTED", "ETC", 35_000, 0)).andExpect(invalidStatus());
        send(create(CONFIRMED_ID, "CONFIRMED", "CONFIRMED", "ETC", 35_000, 0)).andExpect(invalidStatus());
        send(create(CONFIRMED_ID, "REQUESTED", "CANCELLED", "ETC", 35_000, 0)).andExpect(invalidStatus());
        send(create(CANCEL_REQUESTED_ID, "CANCEL_REQUESTED", "CANCELLED", "CUSTOMER", 450_000, 0))
                .andExpect(invalidStatus());
        send(create(CANCELLED_ID, "CANCELLED", "CANCELLED", "CUSTOMER", 5_000, 0)).andExpect(invalidStatus());

        assertNothingChanged(CONFIRMED_ID, "CONFIRMED", "DEPOSIT_PAID", 1051, 1);
        assertNothingChanged(CANCEL_REQUESTED_ID, "CANCEL_REQUESTED", "PAID", 1011, 3);
        assertThat(refundCount(CANCELLED_ID)).isZero();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("수수료가 받은 돈보다 크거나, 거절·여행사 사정 취소에 수수료가 있거나, 인원 미달 사유면 400이고 아무것도 바꾸지 않는다")
    void invalidFeeAndReasonAreBadRequests() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);
        pay(REQUESTED_ID, "DEPOSIT", 35_000);

        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 35_001)).andExpect(invalidInput("cancelFee"));
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "AGENCY", 35_000, 1)).andExpect(invalidInput("cancelFee"));
        send(create(REQUESTED_ID, "REQUESTED", "REJECTED", "CUSTOMER", 35_000, 1)).andExpect(invalidInput("cancelFee"));
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "MIN_PAX_NOT_MET", 35_000, 0)).andExpect(invalidInput("reasonType"));

        assertNothingChanged(CONFIRMED_ID, "CONFIRMED", "DEPOSIT_PAID", 1051, 1);
        assertNothingChanged(REQUESTED_ID, "REQUESTED", "UNPAID", 1011, 3);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("필수 칸 누락·빈 사유·소수 금액은 400 INVALID_INPUT이고, 없는 예약은 404 RESERVATION_NOT_FOUND다")
    void malformedRequests() throws Exception {
        send(post(CREATE_URL, CONFIRMED_ID).contentType("application/json").content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", "  ", "35000", "0"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", "담당자 확인", "35000.5", "0"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", "담당자 확인", "35000", "-1"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        send(create(9_999_999, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 0))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("RESERVATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("같은 예약에 동시에 두 번 환불을 등록하면 한 건만 생기고 예약상태 이력·좌석 반환도 한 번뿐이다")
    void simultaneousCreateMakesOneRefund() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);
        var start = new CyclicBarrier(2);

        List<Integer> statuses;
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(() -> createInParallel(session, start));
            Future<Integer> second = executor.submit(() -> createInParallel(session, start));
            statuses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(refundCount(CONFIRMED_ID)).isEqualTo(1);
        assertThat(history(CONFIRMED_ID)).hasSize(2);
        assertThat(reservedPax(1051)).isEqualTo(0);
    }

    @Test
    @DisplayName("출발건을 다른 트랜잭션이 잠그고 있으면 예약 행을 잠그기 전에 기다린다 — 출발건 → 예약 순서")
    void locksDepartureBeforeReservation() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);

        try (Connection holder = dataSource.getConnection(); var executor = Executors.newSingleThreadExecutor()) {
            holder.setAutoCommit(false);
            holder.createStatement().execute("select id from travel_departure where id = 1051 for update");
            Future<Integer> request = executor.submit(() -> mockMvc.perform(withCsrf(mockMvc,
                    create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 5_000).session(session)))
                    .andReturn().getResponse().getStatus());
            try {
                request.get(1, TimeUnit.SECONDS);
                throw new AssertionError("출발건 잠금을 기다리지 않고 끝났다");
            } catch (TimeoutException expected) {
                // 기다리는 중이다
            }
            // 기다리는 요청이 예약 행을 잡았다면 NOWAIT가 실패한다
            holder.createStatement().execute("select id from reservation where id = " + CONFIRMED_ID + " for update nowait");
            holder.rollback();
            assertThat(request.get(20, TimeUnit.SECONDS)).isEqualTo(200);
        }
        assertThat(refundCount(CONFIRMED_ID)).isEqualTo(1);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("이체 완료를 기록하면 가린 계좌·완료 시각·처리자를 저장하고 결제상태가 환불완료가 되며 이력은 한 번 남는다")
    void completeRecordsMaskedAccountAndRefundsPayment() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);
        send(create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 5_000)).andExpect(status().isOk());
        long refundId = refundId(CONFIRMED_ID);

        send(complete(refundId, "PENDING", "DONE", "예시은행", "123456789012", "홍길동"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(refundId))
                .andExpect(jsonPath("$.data.status").value("DONE"))
                .andExpect(jsonPath("$.data.refundedAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED"))
                .andExpect(jsonPath("$.data.refundAccount").doesNotExist());

        assertThat(jdbc.queryForMap("""
                select status, refund_bank, refund_account, refund_holder, processed_by, updated_by
                from refund where id = ?
                """, refundId)).containsEntry("status", "DONE").containsEntry("refund_bank", "예***")
                .containsEntry("refund_account", "********9012").containsEntry("refund_holder", "홍**")
                .containsEntry("processed_by", 9001L).containsEntry("updated_by", 9001L);
        // 은행명·계좌번호·예금주 원문은 어느 칸에도 남지 않는다
        assertThat(jdbc.queryForObject("select refund::text from refund where id = ?", String.class, refundId))
                .doesNotContain("예시은행", "123456789012", "홍길동");
        assertThat(reservationRow(CONFIRMED_ID)).containsEntry("status", "CANCELLED")
                .containsEntry("payment_status", "REFUNDED");
        assertThat(history(CONFIRMED_ID)).hasSize(3).last().isEqualTo("PAYMENT_STATUS:REFUND_PENDING:REFUNDED:9001:null");
        assertThat(reservedPax(1051)).isEqualTo(0);

        send(complete(refundId, "PENDING", "DONE", "예시은행", "123456789012", "홍길동"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("REFUND_INVALID_STATUS"));
        assertThat(history(CONFIRMED_ID)).hasSize(3);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("양수 대기 환불이 남아 있으면 일부만 완료해도 환불대기이고 마지막 건까지 완료해야 환불완료다")
    void paymentStatusFollowsLastPendingRefund() throws Exception {
        long first = insertRefund(CANCELLED_ID, "PENDING", 10_000);
        long second = insertRefund(CANCELLED_ID, "PENDING", 20_000);
        jdbc.update("update reservation set payment_status = 'REFUND_PENDING' where id = ?", CANCELLED_ID);

        send(complete(first, "PENDING", "DONE", "예시은행", "123456", "김"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REFUND_PENDING"));
        assertThat(history(CANCELLED_ID)).isEmpty();
        send(complete(second, "PENDING", "DONE", "예시은행", "123456", "김"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("REFUNDED"));
        assertThat(history(CANCELLED_ID)).containsExactly("PAYMENT_STATUS:REFUND_PENDING:REFUNDED:9001:null");
        assertThat(jdbc.queryForObject("select refund_holder from refund where id = ?", String.class, first)).isEqualTo("*");
    }

    @Test
    @WithLoginAdmin
    @DisplayName("이체 완료는 대기→완료만 받고, 형식이 틀리면 400, 없는 환불은 404 REFUND_NOT_FOUND다")
    void completeInputAndNotFound() throws Exception {
        long refundId = insertRefund(CANCELLED_ID, "PENDING", 10_000);

        send(complete(refundId, "DONE", "PENDING", "예시은행", "123456", "홍길동")).andExpect(invalidInput("status"));
        send(complete(refundId, "PENDING", "PENDING", "예시은행", "123456", "홍길동")).andExpect(invalidInput("status"));
        send(complete(refundId, "PENDING", "DONE", "예시은행", "12345", "홍길동")).andExpect(invalidInput("refundAccount"));
        send(complete(refundId, "PENDING", "DONE", "예시은행", "12-3456-789", "홍길동")).andExpect(invalidInput("refundAccount"));
        send(complete(refundId, "PENDING", "DONE", "  ", "123456", "홍길동")).andExpect(invalidInput("refundBank"));
        send(complete(refundId, "PENDING", "DONE", "예시은행", "123456", "가".repeat(51))).andExpect(invalidInput("refundHolder"));
        send(complete(9_999_999, "PENDING", "DONE", "예시은행", "123456", "홍길동"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("REFUND_NOT_FOUND"));
        assertThat(jdbc.queryForObject("select status from refund where id = ?", String.class, refundId)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("같은 환불의 이체 완료를 동시에 두 번 보내면 한 번만 처리하고 결제상태 이력도 한 번뿐이다")
    void simultaneousCompleteIsRecordedOnce() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        long refundId = insertRefund(CANCELLED_ID, "PENDING", 10_000);
        jdbc.update("update reservation set payment_status = 'REFUND_PENDING' where id = ?", CANCELLED_ID);
        var start = new CyclicBarrier(2);

        List<Integer> statuses;
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Integer> first = executor.submit(() -> completeInParallel(session, refundId, start));
            Future<Integer> second = executor.submit(() -> completeInParallel(session, refundId, start));
            statuses = List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        assertThat(history(CANCELLED_ID)).containsExactly("PAYMENT_STATUS:REFUND_PENDING:REFUNDED:9001:null");
    }

    @Test
    @WithLoginAdmin
    @DisplayName("목록은 기본이 대기이고 생성 순이며, 완료는 완료 시각이 늦은 순이다. 계좌 칸은 싣지 않는다")
    void listPendingAndDone() throws Exception {
        long pendingFirst = insertRefund(CONFIRMED_ID, "PENDING", 30_000);
        long pendingSecond = insertRefund(CANCELLED_ID, "PENDING", 10_000);
        long doneEarly = insertRefund(CANCEL_REQUESTED_ID, "DONE", 1_000);
        long doneLate = insertRefund(REQUESTED_ID, "DONE", 2_000);
        jdbc.update("update refund set refunded_at = '2026-12-01 10:00:00+09' where id = ?", doneEarly);
        jdbc.update("update refund set refunded_at = '2026-12-01 11:00:00+09' where id = ?", doneLate);

        mockMvc.perform(get("/api/admin/refunds"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(pendingFirst))
                .andExpect(jsonPath("$.data.content[1].id").value(pendingSecond))
                .andExpect(jsonPath("$.data.content[0].reservationNo").value("IE-261201-TESTBB"))
                .andExpect(jsonPath("$.data.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data.content[0].paymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.content[0].cardCancellations").isArray())
                .andExpect(jsonPath("$.data.content[0].cardCancellations").isEmpty())
                .andExpect(jsonPath("$.data.content[0].refundedAt").isEmpty())
                .andExpect(jsonPath("$.data.content[0].refundAccount").doesNotExist())
                .andExpect(jsonPath("$.data.page.totalElements").value(2));
        mockMvc.perform(get("/api/admin/refunds").param("status", "DONE").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(doneLate))
                .andExpect(jsonPath("$.data.content[0].refundedAt").value("2026-12-01T11:00:00+09:00"))
                .andExpect(jsonPath("$.data.page.totalElements").value(2))
                .andExpect(jsonPath("$.data.page.totalPages").value(2));
        mockMvc.perform(get("/api/admin/refunds").param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("로그인하지 않고 환불 API 세 개를 부르면 401이고 아무것도 바뀌지 않는다")
    void anonymousIsRejected() throws Exception {
        pay(CONFIRMED_ID, "DEPOSIT", 35_000);

        mockMvc.perform(withCsrf(mockMvc, create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 0)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(withCsrf(mockMvc, complete(1, "PENDING", "DONE", "예시은행", "123456", "홍길동")))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/refunds")).andExpect(status().isUnauthorized());
        assertNothingChanged(CONFIRMED_ID, "CONFIRMED", "DEPOSIT_PAID", 1051, 1);
    }

    // ── 도우미 ──

    /** 출발건 → 예약 순서로 잠근 트랜잭션 안에서 changeForRefund 를 부른다(A-31이 재사용하는 방식). */
    private void callChangeForRefund(long reservationId, ReservationStatus from, ReservationStatus target) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> reservationService.changeForRefund(
                reservationService.lockForRefund(reservationId), from, target, "직접 호출", 9001L));
    }

    private int createInParallel(MockHttpSession session, CyclicBarrier start) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return mockMvc.perform(withCsrf(mockMvc,
                        create(CONFIRMED_ID, "CONFIRMED", "CANCELLED", "CUSTOMER", 35_000, 5_000).session(session)))
                .andReturn().getResponse().getStatus();
    }

    private int completeInParallel(MockHttpSession session, long refundId, CyclicBarrier start) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return mockMvc.perform(withCsrf(mockMvc,
                        complete(refundId, "PENDING", "DONE", "예시은행", "123456", "홍길동").session(session)))
                .andReturn().getResponse().getStatus();
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, request));
    }

    private static org.springframework.test.web.servlet.ResultMatcher invalidStatus() {
        return result -> {
            status().isConflict().match(result);
            jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS").match(result);
        };
    }

    private static org.springframework.test.web.servlet.ResultMatcher invalidInput(String field) {
        return result -> {
            status().isBadRequest().match(result);
            jsonPath("$.error.code").value("INVALID_INPUT").match(result);
            jsonPath("$.error.fieldErrors[0].field").value(field).match(result);
        };
    }

    private static MockHttpServletRequestBuilder create(
            long reservationId, String from, String to, String reasonType, long expectedPaidTotal, long fee) {
        return create(reservationId, from, to, reasonType, "담당자 확인", String.valueOf(expectedPaidTotal), String.valueOf(fee));
    }

    private static MockHttpServletRequestBuilder create(long reservationId, String from, String to, String reasonType,
                                                        String reason, String expectedPaidTotal, String fee) {
        return post(CREATE_URL, reservationId).contentType("application/json").content("""
                {"fromStatus":"%s","status":"%s","reasonType":"%s","reason":"%s","expectedPaidTotal":%s,"cancelFee":%s}
                """.formatted(from, to, reasonType, reason, expectedPaidTotal, fee));
    }

    private static MockHttpServletRequestBuilder complete(
            long refundId, String from, String to, String bank, String account, String holder) {
        return patch(COMPLETE_URL, refundId).contentType("application/json").content("""
                {"fromStatus":"%s","status":"%s","refundBank":"%s","refundAccount":"%s","refundHolder":"%s"}
                """.formatted(from, to, bank, account, holder));
    }

    /** 입금을 한 건 넣는다(받은 돈 계산에 쓰는 정정 안 된 입금). */
    private void pay(long reservationId, String type, long amount) {
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (?, ?, 'BANK_TRANSFER', ?, now())
                """, reservationId, type, amount);
    }

    /** 환불 행을 직접 넣는다(수수료 0). 완료면 시각·처리자를 채운다. */
    private long insertRefund(long reservationId, String status, long amount) {
        return jdbc.queryForObject("""
                insert into refund (reservation_id, reason_type, paid_total, cancel_fee, refund_amount, status,
                                    refunded_at, processed_by)
                values (?, 'CUSTOMER', ?, 0, ?, ?, case when ? = 'DONE' then now() end, case when ? = 'DONE' then 9001 end)
                returning id
                """, Long.class, reservationId, amount, amount, status, status, status);
    }

    private long refundId(long reservationId) {
        return jdbc.queryForObject("select id from refund where reservation_id = ?", Long.class, reservationId);
    }

    private long refundCount(long reservationId) {
        return jdbc.queryForObject("select count(*) from refund where reservation_id = ?", Long.class, reservationId);
    }

    private Map<String, Object> reservationRow(long id) {
        return jdbc.queryForMap("select status, payment_status from reservation where id = ?", id);
    }

    private int reservedPax(long departureId) {
        return jdbc.queryForObject("select reserved_pax from travel_departure where id = ?", Integer.class, departureId);
    }

    /** 상태 이력을 "칸:이전:이후:처리자:사유" 글자로 id 순서대로 돌려준다. 첫 신청 이력이 없는 시험 데이터라 바뀐 것만 나온다. */
    private List<String> history(long reservationId) {
        return jdbc.queryForList("""
                select field || ':' || from_value || ':' || to_value || ':' || changed_by_id || ':' || coalesce(reason, 'null')
                from reservation_status_history where reservation_id = ? order by id
                """, String.class, reservationId);
    }

    /** 실패한 요청이 예약상태·결제상태·환불·이력·좌석을 하나도 바꾸지 않았다. */
    private void assertNothingChanged(long reservationId, String status, String paymentStatus, long departureId, int pax) {
        assertThat(reservationRow(reservationId)).containsEntry("status", status).containsEntry("payment_status", paymentStatus);
        assertThat(refundCount(reservationId)).isZero();
        assertThat(history(reservationId)).isEmpty();
        assertThat(reservedPax(departureId)).isEqualTo(pax);
    }
}
