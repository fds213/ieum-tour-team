package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.login;
import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@Sql("/reservation/list-fixtures.sql")
@Sql(statements = {"delete from payment", "delete from reservation_status_history",
        "delete from reservation_traveler", "delete from reservation"}, executionPhase = AFTER_TEST_METHOD)
class AdminPaymentApiTest {

    private static final long RESERVATION_ID = 7101;
    private static final String URL = "/api/admin/reservations/{id}/payments";
    private static final String PAID_AT = "2026-12-08T14:10:00+09:00";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;

    @Test
    @WithLoginAdmin
    @DisplayName("입금을 등록하고 정정하면 같은 예약 상세의 합계와 결제 이력에 반영된다")
    void showsRegistrationAndVoidInReservationDetail() throws Exception {
        UUID key = UUID.randomUUID();
        send(register(key, "30000", PAID_AT)).andExpect(status().isOk());
        long id = paymentId(key);

        mockMvc.perform(get("/api/admin/reservations/{id}", RESERVATION_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.paidAmount").value(30000))
                .andExpect(jsonPath("$.data.payments[0].id").value(id));

        send(voidRequest(id)).andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/reservations/{id}", RESERVATION_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.paidAmount").value(0))
                .andExpect(jsonPath("$.data.balanceAmount").value(1028000))
                .andExpect(jsonPath("$.data.payments[0].id").value(id))
                .andExpect(jsonPath("$.data.payments[0].voidedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.statusHistory[0].fromValue").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.statusHistory[0].toValue").value("UNPAID"))
                .andExpect(jsonPath("$.data.statusHistory[0].changedByName").value("시험 관리자"));
    }

    @Test
    @WithLoginAdmin
    void retryChecksStoredInputBeforeCurrentReservationStatus() throws Exception {
        UUID key = UUID.randomUUID();
        send(register(key, "30000", PAID_AT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"));
        long id = paymentId(key);
        jdbc.update("update reservation set status = 'CANCELLED' where id = ?", RESERVATION_ID);

        send(register(key, "30000", "2026-12-08T05:10:00Z"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(id));
        send(register(key, "30001", PAID_AT))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("PAYMENT_REQUEST_CONFLICT"));
        send(register(UUID.randomUUID(), "30000", PAID_AT))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("PAYMENT_NOT_EDITABLE"));
        assertThat(paymentCount()).isEqualTo(1);
    }

    @Test
    @WithLoginAdmin
    void fullPaymentVoidPreservesExtraAndReplayReturnsOriginalId() throws Exception {
        jdbc.update("""
                insert into payment (reservation_id, payment_type, method, amount, paid_at)
                values (?, 'EXTRA', 'BANK_TRANSFER', 5000, now())
                """, RESERVATION_ID);
        UUID key = UUID.randomUUID();
        send(register(key, "1028000", PAID_AT))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paidAmount").value(1033000))
                .andExpect(jsonPath("$.data.balanceAmount").value(0))
                .andExpect(jsonPath("$.data.paymentStatus").value("PAID"));

        long id = paymentId(key);
        send(voidRequest(id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paidAmount").value(5000))
                .andExpect(jsonPath("$.data.balanceAmount").value(1028000))
                .andExpect(jsonPath("$.data.paymentStatus").value("UNPAID"));
        send(voidRequest(id)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PAYMENT_ALREADY_VOIDED"));
        send(register(key, "1028000", PAID_AT))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(id)).andExpect(jsonPath("$.data.voidedAt").isNotEmpty())
                .andExpect(jsonPath("$.data.paidAmount").value(5000));
        assertThat(jdbc.queryForList("""
                select from_value || ':' || to_value || ':' || changed_by_id
                from reservation_status_history
                where reservation_id = ? and field = 'PAYMENT_STATUS' order by id
                """, String.class, RESERVATION_ID)).containsExactly("UNPAID:PAID:9001", "PAID:UNPAID:9001");
        assertThat(jdbc.queryForObject("""
                select void_reason from payment where id = ? and recorded_by = 9001 and voided_by = 9001
                """, String.class, id)).isEqualTo("중복 등록");
    }

    @Test
    void simultaneousRetriesShareOnePaymentAndSeparateKeysCreateSeparatePayments() throws Exception {
        MockHttpSession session = login(mockMvc, "test-super");
        UUID key = UUID.randomUUID();
        var start = new CyclicBarrier(2);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var first = executor.submit(() -> registerInParallel(session, key, start));
            var second = executor.submit(() -> registerInParallel(session, key, start));
            var firstResponse = first.get(15, TimeUnit.SECONDS);
            long id = paymentId(key);
            firstResponse.andExpect(jsonPath("$.data.id").value(id));
            second.get(15, TimeUnit.SECONDS).andExpect(jsonPath("$.data.id").value(id));
        }
        assertThat(paymentCount()).isEqualTo(1);
        send(register(UUID.randomUUID(), "30000", PAID_AT).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.paidAmount").value(60000));
        assertThat(paymentCount()).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history where reservation_id = ?",
                Long.class, RESERVATION_ID)).isEqualTo(1);
    }

    @Test
    @WithLoginAdmin
    void rejectsFractionalInputAndRollsBackOverflow() throws Exception {
        send(register(UUID.randomUUID(), "100.5", PAID_AT))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        send(register(UUID.randomUUID(), "9223372036854775807", PAID_AT)).andExpect(status().isOk());
        send(register(UUID.randomUUID(), "1", PAID_AT))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        assertThat(paymentCount()).isEqualTo(1);
    }

    private ResultActions registerInParallel(MockHttpSession session, UUID key, CyclicBarrier start)
            throws Exception {
        start.await(5, TimeUnit.SECONDS);
        return send(register(key, "30000", PAID_AT).session(session)).andExpect(status().isOk());
    }

    private long paymentId(UUID key) {
        return jdbc.queryForObject("select id from payment where reservation_id = ? and request_id = ?",
                Long.class, RESERVATION_ID, key);
    }

    private long paymentCount() {
        return jdbc.queryForObject("select count(*) from payment where reservation_id = ?", Long.class, RESERVATION_ID);
    }

    private ResultActions send(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, request));
    }

    private static MockHttpServletRequestBuilder register(UUID key, String amount, String paidAt) {
        return post(URL, RESERVATION_ID).contentType("application/json").content("""
                {"paymentType":"DEPOSIT","amount":%s,"depositorName":"김이음","paidAt":"%s","requestId":"%s"}
                """.formatted(amount, paidAt, key));
    }

    private static MockHttpServletRequestBuilder voidRequest(long id) {
        return patch(URL + "/{paymentId}/void", RESERVATION_ID, id).contentType("application/json")
                .content("{\"reason\":\"  중복 등록  \"}");
    }
}
