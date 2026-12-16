package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.dto.AdminReservationStatusRequest;
import com.ieumtour.reservation.entity.ReservationStatus;
import com.ieumtour.reservation.service.AdminPaymentService;
import com.ieumtour.reservation.service.AdminReservationService;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class AdminReservationCompletionApiTest {

    private static final String DETAIL = "/api/admin/reservations/7101";
    private static final String STATUS = DETAIL + "/status";
    private static final String COMPLETE = """
            {"fromStatus":"CONFIRMED","status":"COMPLETED","reason":"  귀국 확인  "}
            """;
    private static final String UNDO = """
            {"fromStatus":"COMPLETED","status":"CONFIRMED","reason":"예약 착오"}
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired MovableClockConfig.MovableClock clock;
    @Autowired TransactionTemplate transaction;
    @Autowired AdminPaymentService payments;
    @Autowired AdminReservationService reservations;

    /** 귀국일인 12일 0시 직전에 시작한다. */
    @BeforeEach
    void prepare() {
        clock.advance(Duration.ofDays(10).plusHours(12).minusSeconds(1));
        jdbc.update("update reservation set status='CONFIRMED', confirmed_at=requested_at where id=7101");
    }

    /** 다른 시험에서 같은 시계를 쓸 수 있다. */
    @AfterEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("귀국일 자정부터 완료하고 당일 끝까지 되돌린다. 이틀 뒤 재완료한 날에도 다시 되돌릴 수 있다")
    void boundaries() throws Exception {
        jdbc.update("update reservation set payment_status='PAID' where id=7101");
        send(patch(STATUS), COMPLETE).andExpect(status().isUnauthorized());
        var admin = login(mvc, "test-super");
        send(patch(STATUS).session(admin), COMPLETE).andExpect(status().isConflict());
        send(patch("/api/admin/reservations/999999/status").session(admin), COMPLETE).andExpect(status().isNotFound());
        clock.advance(Duration.ofSeconds(1));
        send(patch(STATUS).session(admin), COMPLETE.replace("귀국 확인", "")).andExpect(status().isBadRequest());
        send(patch(STATUS).session(admin), COMPLETE).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        detail("COMPLETED", "PAID", 1).andExpect(jsonPath("$.data.statusHistory[0].reason").value("귀국 확인"))
                .andExpect(jsonPath("$.data.statusHistory[0].changedById").value(9001));
        send(patch(STATUS).session(admin), COMPLETE).andExpect(status().isConflict());
        send(patch(STATUS).session(admin), UNDO.replace("예약 착오", "가".repeat(501))).andExpect(status().isBadRequest());
        clock.advance(Duration.ofDays(1).minusSeconds(1));
        send(patch(STATUS).session(login(mvc, "test-super")), UNDO).andExpect(status().isOk());
        clock.advance(Duration.ofDays(1).plusSeconds(1));
        var later = login(mvc, "test-super");
        send(patch(STATUS).session(later), COMPLETE).andExpect(status().isOk());
        send(patch(STATUS).session(later), UNDO).andExpect(status().isOk());
        send(patch(STATUS).session(later), UNDO).andExpect(status().isConflict());
        detail("CONFIRMED", "PAID", 4).andExpect(jsonPath("$.data.statusHistory[0].reason").value("예약 착오"));
    }

    @Test
    @DisplayName("총액 0원은 입금대기도 완료한다. 다음 날 자정이나 완료 이력이 없을 때는 되돌리지 않는다")
    void free() throws Exception {
        clock.advance(Duration.ofSeconds(1));
        var admin = login(mvc, "test-super");
        send(patch(STATUS).session(admin), UNDO).andExpect(status().isConflict());
        send(patch(STATUS).session(admin), COMPLETE).andExpect(status().isConflict());
        jdbc.update("update reservation set total_amount=0 where id=7101");
        send(patch(STATUS).session(admin), COMPLETE).andExpect(status().isOk());
        clock.advance(Duration.ofDays(1));
        send(patch(STATUS).session(login(mvc, "test-super")), UNDO).andExpect(status().isConflict());
        detail("COMPLETED", "UNPAID", 1);
        jdbc.update("delete from reservation_status_history where reservation_id=7101");
        send(patch(STATUS).session(login(mvc, "test-super")), UNDO).andExpect(status().isConflict());
        detail("COMPLETED", "UNPAID", 0);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("예약확정이 아니거나 행사취소된 출발건이면 완료하지 않는다")
    void unavailable() throws Exception {
        clock.advance(Duration.ofSeconds(2));
        for (String state : new String[]{"REQUESTED", "CANCEL_REQUESTED", "CANCELLED", "REJECTED"}) {
            jdbc.update("update reservation set status=?, payment_status='PAID' where id=7101", state);
            send(patch(STATUS), COMPLETE.replace("CONFIRMED", state)).andExpect(status().isConflict());
        }
        jdbc.update("update reservation set status='CONFIRMED' where id=7101");
        jdbc.update("update travel_departure set status='CANCELLED' where id=1011");
        send(patch(STATUS), COMPLETE).andExpect(status().isConflict());
        detail("CONFIRMED", "PAID", 0);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("잔금 정정과 여행완료는 먼저 잠근 쪽만 성공한다. 완료 뒤 재전송은 원래 입금만 돌려준다")
    void overlapping(boolean completeFirst) throws Exception {
        clock.advance(Duration.ofSeconds(1));
        String url = DETAIL + "/payments";
        String balance = """
                {"paymentType":"BALANCE","amount":828000,"depositorName":"시험",
                 "paidAt":"2026-12-09T11:00:00+09:00","requestId":"%s"}
                """;
        var admin = login(mvc, "test-super");
        send(post(url).session(admin), balance.replace("BALANCE", "DEPOSIT").replace("828000", "200000")
                .formatted(UUID.randomUUID())).andExpect(status().isOk());
        String body = balance.formatted(UUID.randomUUID());
        send(post(url).session(admin), body).andExpect(status().isOk());
        long id = jdbc.queryForObject("select id from payment where reservation_id=7101 and payment_type='BALANCE'", Long.class);
        String correction = url + "/" + id + "/void";
        String reason = """
                {"reason":"중복"}
                """;
        try (var pool = Executors.newSingleThreadExecutor()) {
            var second = transaction.execute(tx -> {
                if (completeFirst) {
                    reservations.changeStatus(7101, new AdminReservationStatusRequest(ReservationStatus.CONFIRMED,
                            null, ReservationStatus.COMPLETED, "귀국 확인"), 9001);
                } else {
                    payments.voidPayment(7101, id, "중복", 9001);
                }
                var attempt = pool.submit(() -> send(patch(completeFirst ? correction : STATUS).session(admin),
                        completeFirst ? reason : COMPLETE));
                org.awaitility.Awaitility.await().pollInSameThread().until(() -> jdbc.queryForObject("""
                        select exists(select 1 from pg_stat_get_backend_idset() as b(id)
                            where pg_backend_pid() = any(pg_blocking_pids(pg_stat_get_backend_pid(b.id))))
                        """, Boolean.class));
                return attempt;
            });
            second.get(10, TimeUnit.SECONDS).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code")
                    .value(completeFirst ? "PAYMENT_NOT_EDITABLE" : "RESERVATION_INVALID_STATUS"));
        }
        if (completeFirst) {
            send(post(url).session(admin), body).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
            send(post(url).session(admin), balance.formatted(UUID.randomUUID())).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("PAYMENT_NOT_EDITABLE"));
            send(patch(STATUS).session(admin), UNDO.replace("CONFIRMED", "CANCELLED")).andExpect(status().isConflict());
            send(post(DETAIL + "/refunds").session(admin), """
                    {"fromStatus":"COMPLETED","status":"CANCELLED","reasonType":"CUSTOMER",
                     "reason":"취소","expectedPaidTotal":1028000,"cancelFee":0}
                    """).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("RESERVATION_INVALID_STATUS"));
            detail("COMPLETED", "PAID", 3).andExpect(jsonPath("$.data.payments.length()").value(2));
            send(patch(STATUS).session(admin), UNDO).andExpect(status().isOk());
            send(patch(correction).session(admin), reason).andExpect(status().isOk());
        }
        detail("CONFIRMED", "DEPOSIT_PAID", completeFirst ? 5 : 3);
    }

    @ParameterizedTest(name = "여행완료 먼저 = {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("당일치기 여행의 행사취소와 여행완료는 먼저 잠근 요청만 성공하고, 완료를 되돌리면 취소할 수 있다")
    void departureCancellation(boolean completeFirst) throws Exception {
        clock.advance(Duration.ofSeconds(1));
        jdbc.update("update travel_departure set departure_date=return_date where id=1011");
        jdbc.update("update reservation set payment_status='PAID' where id=7101");
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                select id, 'FULL', 'BANK_TRANSFER', total_amount, requested_at from reservation where id in (7101, 7103)
                """);
        var departure = jdbc.queryForMap("select * from travel_departure where id=1011");
        var others = jdbc.queryForList("select * from reservation where departure_id=1011 and id<>7101 order by id");
        var reservationAdmin = login(mvc, "test-super");
        var departureAdmin = login(mvc, "test-super");
        Callable<ResultActions> complete = () -> send(patch(STATUS).session(reservationAdmin), COMPLETE);
        Callable<ResultActions> cancel = () -> send(post("/api/admin/departures/1011/cancel").session(departureAdmin), """
                {"fromStatus":"OPEN","reasonType":"AGENCY","confirmationDate":"2026-12-12"}
                """);

        ResultActions cancelled;
        if (completeFirst) {
            overlap(complete, cancel, "DEPARTURE_INVALID_STATUS")
                    .andExpect(jsonPath("$.data.status").value("COMPLETED"));
            detail("COMPLETED", "PAID", 1);
            assertThat(jdbc.queryForMap("select * from travel_departure where id=1011")).isEqualTo(departure);
            assertThat(jdbc.queryForList("select * from reservation where departure_id=1011 and id<>7101 order by id"))
                    .isEqualTo(others);
            assertThat(jdbc.queryForList("select reservation_id from reservation_status_history", Long.class))
                    .containsExactly(7101L);

            send(patch(STATUS).session(reservationAdmin), UNDO).andExpect(status().isOk());
            detail("CONFIRMED", "PAID", 2);
            cancelled = cancel.call().andExpect(status().isOk());
        } else {
            cancelled = overlap(cancel, complete, "RESERVATION_INVALID_STATUS");
        }

        cancelled.andExpect(jsonPath("$.data.status").value("CANCELLED"))
                .andExpect(jsonPath("$.data.cancelledReservationCount").value(3))
                .andExpect(jsonPath("$.data.pendingRefundCount").value(2));
        assertThat(jdbc.queryForMap("select status, reserved_pax from travel_departure where id=1011"))
                .containsEntry("status", "CANCELLED").containsEntry("reserved_pax", 0);
        assertThat(jdbc.queryForList("""
                select id || ':' || status || ':' || payment_status from reservation where departure_id=1011 order by id
                """, String.class)).containsExactly("7101:CANCELLED:REFUND_PENDING", "7103:CANCELLED:REFUND_PENDING",
                        "7104:CANCELLED:UNPAID", "7105:CANCELLED:UNPAID");
        assertThat(jdbc.queryForList("""
                select reservation_id || ':' || status || ':' || refund_amount from refund order by reservation_id
                """, String.class)).containsExactly("7101:PENDING:1028000", "7103:PENDING:450000");
        // 새 취소 3건과 환불대기 2건에, 완료가 먼저였을 때만 완료와 되돌리기 이력이 남는다.
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history", Integer.class))
                .isEqualTo(completeFirst ? 7 : 5);
    }

    /** 출발건을 잠시 잡아 두고 두 요청이 순서대로 기다리는 것을 확인한 뒤 잠금을 푼다. */
    private ResultActions overlap(Callable<ResultActions> first, Callable<ResultActions> second, String error)
            throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            var requests = transaction.execute(tx -> {
                int blocker = jdbc.queryForObject("select pg_backend_pid() from travel_departure where id=1011 for update",
                        Integer.class);
                var winner = pool.submit(first);
                int firstPid = waitingFor(blocker);
                var loser = pool.submit(second);
                waitingFor(firstPid);
                return List.of(winner, loser);
            });
            var success = requests.getFirst().get(10, TimeUnit.SECONDS).andExpect(status().isOk());
            requests.getLast().get(10, TimeUnit.SECONDS).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value(error));
            return success;
        }
    }

    /** 지정한 PostgreSQL 연결의 잠금이 풀리기를 기다리는 연결 번호를 읽는다. */
    private int waitingFor(int blocker) {
        return org.awaitility.Awaitility.await("출발건 잠금 대기 확인").pollInSameThread().until(() -> jdbc.queryForList("""
                select pid from pg_locks where not granted and ? = any(pg_blocking_pids(pid))
                """, Integer.class, blocker), pids -> pids.size() == 1).getFirst();
    }

    /** 매 요청마다 화면처럼 CSRF 값을 붙인다. */
    private ResultActions send(MockHttpServletRequestBuilder request, String body) throws Exception {
        return mvc.perform(withCsrf(mvc, request.contentType("application/json").content(body)));
    }

    /** 새 세션에서 상세를 다시 읽어 기존 확정 시각과 좌석도 확인한다. */
    private ResultActions detail(String state, String payment, int count) throws Exception {
        assertThat(jdbc.queryForObject("select count(*) from refund", Integer.class)).isZero();
        return mvc.perform(get(DETAIL).session(login(mvc, "test-super"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value(state)).andExpect(jsonPath("$.data.paymentStatus").value(payment))
                .andExpect(jsonPath("$.data.statusHistory.length()").value(count))
                .andExpect(jsonPath("$.data.confirmedAt").value("2026-12-01T00:00:00+09:00"))
                .andExpect(jsonPath("$.data.departure.reservedPax").value(5));
    }
}
