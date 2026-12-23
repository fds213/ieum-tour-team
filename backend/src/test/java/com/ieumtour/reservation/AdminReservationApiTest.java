package com.ieumtour.reservation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.dto.ReservationSaveCommand;
import com.ieumtour.reservation.dto.ReservationSaveCommand.Traveler;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import com.ieumtour.reservation.service.ReservationService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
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
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = {"/member/fixtures.sql", "/product/fixtures.sql"}, executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_CLASS)
@Sql("/reservation/list-fixtures.sql")
@Sql(statements = {"delete from payment", "delete from card_payment_attempt", "delete from reservation_status_history",
        "delete from reservation_traveler", "delete from reservation"},
        executionPhase = AFTER_TEST_METHOD)
class AdminReservationApiTest {

    @Test
    @DisplayName("관리자 예약 상세는 인증과 관리자 권한을 확인한다")
    void detailRequiresAdmin() throws Exception {
        mockMvc.perform(get(URL + "/7101")).andExpect(status().isUnauthorized());
        mockMvc.perform(get(URL + "/7101").with(user("일반 사용자").roles("USER")))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("존재하지 않는 예약 상세는 404를 반환한다")
    void missingDetail() throws Exception {
        mockMvc.perform(get(URL + "/99999999")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_NOT_FOUND"));
    }

    @Test
    @WithLoginAdmin
    @Transactional
    @DisplayName("예약 상세는 연락처와 좌석 설정, 정정된 입금 및 관리자 이력을 조회한다")
    void readsDetail() throws Exception {
        jdbc.update("update travel_departure set max_pax = null where id = 1011");
        jdbc.update("insert into site_setting (setting_key, setting_value) values ('infant_occupies_seat', 'false') "
                + "on conflict (setting_key) do update set setting_value = excluded.setting_value");
        jdbc.update("""
                insert into reservation_traveler (reservation_id, age_type, name, birth_date, gender, phone, price)
                values (7101, 'ADULT', '시험 여행자', '1990-01-01', 'FEMALE', '01033334444', 450000)
                """);
        jdbc.update("""
                insert into payment (id, reservation_id, payment_type, method, amount, paid_at, voided_at, void_reason)
                values (7401, 7101, 'FULL', 'BANK_TRANSFER', 100000, '2026-12-01 10:00+09', null, null),
                       (7402, 7101, 'EXTRA', 'BANK_TRANSFER', 5000, '2026-12-01 11:00+09', null, null),
                       (7403, 7101, 'DEPOSIT', 'BANK_TRANSFER', 30000, '2026-12-01 11:00+09',
                        '2026-12-01 12:00+09', '중복 입금')
                """);
        jdbc.update("""
                insert into reservation_status_history
                    (reservation_id, field, from_value, to_value, changed_by_type, changed_by_id, reason, created_at)
                values (7101, 'STATUS', null, 'REQUESTED', 'CUSTOMER', null, null, '2026-12-01 00:00+09'),
                       (7101, 'PAYMENT_STATUS', 'PAID', 'DEPOSIT_PAID', 'ADMIN', 9001, '입금 정정', '2026-12-01 12:00+09')
                """);

        mockMvc.perform(get(URL + "/7101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationNo").value("IE-261201-TESTAA"))
                .andExpect(jsonPath("$.data.requestedAt").value("2026-12-01T00:00:00+09:00"))
                .andExpect(jsonPath("$.data.bookerPhone").value("01012345678"))
                .andExpect(jsonPath("$.data.bookerEmail").value("list@example.test"))
                .andExpect(jsonPath("$.data.travelers[0].phone").value("01033334444"))
                .andExpect(jsonPath("$.data.departure.id").value(1011))
                .andExpect(jsonPath("$.data.departure.maxPax").value(nullValue()))
                .andExpect(jsonPath("$.data.infantOccupiesSeat").value(false))
                .andExpect(jsonPath("$.data.cardPayments").isArray())
                .andExpect(jsonPath("$.data.cardPayments").isEmpty())
                .andExpect(jsonPath("$.data.payments[*].id", contains(7403, 7402, 7401)))
                .andExpect(jsonPath("$.data.payments[0].voidedAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.payments[0].voidReason").value("중복 입금"))
                .andExpect(jsonPath("$.data.paidAmount").value(105000))
                .andExpect(jsonPath("$.data.balanceAmount").value(928000))
                .andExpect(jsonPath("$.data.statusHistory[0].changedByName").value("시험 관리자"))
                .andExpect(jsonPath("$.data.statusHistory[0].fromValue").value("PAID"))
                .andExpect(jsonPath("$.data.statusHistory[1].changedById").value(nullValue()))
                .andExpect(jsonPath("$.data.cashReceiptRequested").value(nullValue()))
                .andExpect(jsonPath("$.data.options").isEmpty())
                .andExpect(jsonPath("$.data.memos").isEmpty());
    }

    @Test
    @WithLoginAdmin
    @Transactional
    @DisplayName("관리자 상세는 해당 예약에서 승인을 시작한 주문만 최신순으로 보내고 재조회 담당자와 사유를 보여 준다")
    void detailCardPayments() throws Exception {
        jdbc.update("update reservation set payment_method = 'CARD' where id in (7101, 7105)");
        jdbc.update("""
                insert into card_payment_attempt
                    (reservation_id, order_id, payment_type, amount, due_at, expires_at, status)
                values (7101, 'prepared', 'FULL', 1028000, '2026-12-03 23:59+09', '2026-12-01 09:00+09', 'READY')
                """);
        mockMvc.perform(get(URL + "/7101")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cardPayments").isEmpty());

        // 한 예약에 준비와 확인 필요 주문을 동시에 둘 수 없다.
        jdbc.update("update card_payment_attempt set status = 'EXPIRED' where order_id = 'prepared'");
        jdbc.update("""
                insert into card_payment_attempt
                    (reservation_id, order_id, payment_type, amount, due_at, expires_at, status, payment_key,
                     request_id, confirm_started_at, approved_at, result_code, reconciled_by, reconciled_at, reconcile_reason)
                values
                    (7101, 'checking', 'BALANCE', 828000, '2026-12-03 23:59+09', '2026-12-01 12:10+09',
                     'CHECK_REQUIRED', 'private-check', gen_random_uuid(), '2026-12-01 12:00+09', null,
                     'NO_RESPONSE', 9001, '2026-12-01 12:05+09', '승인 결과 재확인'),
                    (7101, 'failed', 'DEPOSIT', 200000, '2026-12-03 23:59+09', '2026-12-01 10:10+09',
                     'FAILED', 'private-failed', gen_random_uuid(), '2026-12-01 10:00+09', null,
                     'EXPIRED', null, null, null),
                    (7101, 'approved', 'DEPOSIT', 200000, '2026-12-03 23:59+09', '2026-12-01 11:10+09',
                     'APPROVED', 'private-approved', gen_random_uuid(), '2026-12-01 11:00+09',
                     '2026-12-01 11:01+09', null, null, null, null),
                    (7105, 'earlier', 'FULL', 450000, '2026-12-03 23:59+09', '2026-12-01 13:10+09',
                     'FAILED', 'private-earlier', gen_random_uuid(), '2026-12-01 13:00+09', null,
                     'ABORTED', null, null, null),
                    (7105, 'other', 'FULL', 450000, '2026-12-03 23:59+09', '2026-12-01 13:10+09',
                     'CONFIRMING', 'private-other', gen_random_uuid(), '2026-12-01 13:00+09', null,
                     null, null, null, null)
                """);

        String body = mockMvc.perform(get(URL + "/7101")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cardPayments[*].orderId", contains("checking", "approved", "failed")))
                .andExpect(jsonPath("$.data.cardPayments[*].status", contains("CHECK_REQUIRED", "APPROVED", "FAILED")))
                .andExpect(jsonPath("$.data.cardPayments[0].paymentType").value("BALANCE"))
                .andExpect(jsonPath("$.data.cardPayments[0].amount").value(828000))
                .andExpect(jsonPath("$.data.cardPayments[0].confirmStartedAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.cardPayments[0].resultCode").value("NO_RESPONSE"))
                .andExpect(jsonPath("$.data.cardPayments[0].reconciledAt").value("2026-12-01T12:05:00+09:00"))
                .andExpect(jsonPath("$.data.cardPayments[0].reconciledByName").value("시험 관리자"))
                .andExpect(jsonPath("$.data.cardPayments[0].reconcileReason").value("승인 결과 재확인"))
                .andExpect(jsonPath("$.data.cardPayments[1].approvedAt").value("2026-12-01T11:01:00+09:00"))
                .andExpect(jsonPath("$.data.cardPayments[1].reconciledByName").value(nullValue()))
                .andExpect(jsonPath("$.data.cardPayments[2].resultCode").value("EXPIRED"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("paymentKey", "requestId", "private-");
        for (String requestId : jdbc.queryForList(
                "select request_id::text from card_payment_attempt where request_id is not null", String.class)) {
            assertThat(body).doesNotContain(requestId);
        }

        // 승인 시작 시각이 같으면 나중에 저장한 주문을 먼저 보낸다.
        mockMvc.perform(get(URL + "/7105")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cardPayments[*].orderId", contains("other", "earlier")))
                .andExpect(jsonPath("$.data.cardPayments[*].status", contains("CONFIRMING", "FAILED")));
    }

    @Test
    @WithLoginAdmin
    @Transactional
    @DisplayName("무통장 예약은 카드 주문이 잘못 연결돼 있어도 카드 내역을 빈 배열로 보낸다")
    void bankDetailOmitsCardAttempts() throws Exception {
        jdbc.update("""
                insert into card_payment_attempt
                    (reservation_id, order_id, payment_type, amount, due_at, expires_at, status,
                     payment_key, request_id, confirm_started_at)
                values (7101, 'unexpected', 'FULL', 1028000, '2026-12-03 23:59+09', '2026-12-01 10:10+09',
                        'CONFIRMING', 'private-unexpected', gen_random_uuid(), '2026-12-01 10:00+09')
                """);

        mockMvc.perform(get(URL + "/7101")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentMethod").value("BANK_TRANSFER"))
                .andExpect(jsonPath("$.data.cardPayments").isArray())
                .andExpect(jsonPath("$.data.cardPayments").isEmpty());
    }

    @Test
    @WithLoginAdmin
    @Transactional
    @DisplayName("유아 좌석 설정이 없으면 기본으로 포함하고 빈 내역은 빈 배열로 반환한다")
    void detailUsesDefaultInfantSeatSetting() throws Exception {
        jdbc.update("delete from site_setting where setting_key = 'infant_occupies_seat'");
        mockMvc.perform(get(URL + "/7102")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.infantOccupiesSeat").value(true))
                .andExpect(jsonPath("$.data.payments").isEmpty())
                .andExpect(jsonPath("$.data.travelers").isEmpty())
                .andExpect(jsonPath("$.data.statusHistory").isEmpty())
                .andExpect(jsonPath("$.data.paidAmount").value(0))
                .andExpect(jsonPath("$.data.balanceAmount").value(330000));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @WithLoginAdmin
    @Transactional
    @DisplayName("예약 상세는 저장된 현금영수증 신청 여부를 그대로 반환한다")
    void detailReadsCashReceiptRequest(boolean requested) throws Exception {
        jdbc.update("update reservation set cash_receipt_requested = ? where id = 7101", requested);

        mockMvc.perform(get(URL + "/7101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cashReceiptRequested").value(requested));
    }

    private static final String URL = "/api/admin/reservations";
    private static final String RESERVATION_NO = "IE-261201-NEWWEB";

    @Autowired MockMvc mockMvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired ReservationService reservationService;
    @Autowired TransactionTemplate transaction;

    @Test
    @DisplayName("예약 목록은 관리자만 조회한다")
    void requiresAdmin() throws Exception {
        mockMvc.perform(get(URL)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));
        mockMvc.perform(get(URL).with(user("일반 사용자").roles("USER"))).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("신청 시각, ID 내림차순으로 한 쪽을 조회하고 휴대폰을 가린다")
    void listsLatestFirst() throws Exception {
        mockMvc.perform(get(URL).param("page", "0").param("size", "3"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[*].id", contains(7104, 7103, 7102)))
                .andExpect(jsonPath("$.data.content[2].requestedAt").value("2026-12-01T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.content[2].productName").value("준비중 상품"))
                .andExpect(jsonPath("$.data.content[2].departureDate").value("2026-12-18"))
                .andExpect(jsonPath("$.data.content[2].bookerPhone").value("011-****-1234"))
                .andExpect(jsonPath("$.data.content[2].bookerEmail").doesNotExist())
                .andExpect(jsonPath("$.data.page.totalElements").value(5))
                .andExpect(jsonPath("$.data.page.totalPages").value(2));
        mockMvc.perform(get(URL).param("page", "-1").param("size", "500"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page.number").value(0))
                .andExpect(jsonPath("$.data.page.size").value(100));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("같은 필터의 값은 OR, 분류가 다른 필터는 AND이고 한국 날짜 경계를 따른다")
    void filters() throws Exception {
        mockMvc.perform(get(URL).param("status", "REQUESTED", "CANCEL_REQUESTED")
                        .param("paymentStatus", "UNPAID", "PAID").param("channel", "WEB", "EMAIL")
                        .param("productId", "101").param("departureDateFrom", "2026-12-10")
                        .param("departureDateTo", "2026-12-10").param("requestedAtFrom", "2026-12-01")
                        .param("requestedAtTo", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7103, 7101)))
                .andExpect(jsonPath("$.data.page.totalElements").value(2));
        mockMvc.perform(get(URL).param("requestedAtFrom", "2026-12-01").param("requestedAtTo", "2026-12-01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7103, 7102, 7101)));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("시작일이나 종료일만 보낸 날짜 필터도 적용한다")
    void filtersByOneDateBoundary() throws Exception {
        mockMvc.perform(get(URL).param("requestedAtFrom", "2026-12-02").param("requestedAtTo", ""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7104)));
        mockMvc.perform(get(URL).param("requestedAtTo", "2026-11-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7105)));
        mockMvc.perform(get(URL).param("departureDateFrom", "2026-12-18"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7102)));
        mockMvc.perform(get(URL).param("departureDateTo", "2026-12-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7104, 7103, 7101, 7105)));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("예약번호·이름·전화번호를 검색하고 와일드카드를 문자 그대로 처리한다")
    void searches() throws Exception {
        mockMvc.perform(get(URL).param("q", " testaa ")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7101)));
        mockMvc.perform(get(URL).param("q", "sAmPlE")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7102, 7101)));
        mockMvc.perform(get(URL).param("q", "1234 - 5678")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7101)));
        mockMvc.perform(get(URL).param("q", "_")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(7103)));
        mockMvc.perform(get(URL).param("q", "%")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.page.totalElements").value(0));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("잘못된 필터, 반대 날짜 범위, 사용자 정렬은 칸별 오류로 거절한다")
    void invalidFilters() throws Exception {
        mockMvc.perform(get(URL).param("status", "BAD").param("productId", "no"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'status')]").isNotEmpty())
                .andExpect(jsonPath("$.error.fieldErrors[?(@.field == 'productId')]").isNotEmpty());
        mockMvc.perform(get(URL).param("requestedAtFrom", "2026-12-02").param("requestedAtTo", "2026-12-01")
                        .param("departureDateFrom", "2026-12-04").param("departureDateTo", "2026-12-03"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("departureDateTo", "requestedAtTo")));
        mockMvc.perform(get(URL).param("sort", "")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("sort"));
        mockMvc.perform(get(URL).param("sort", "requestedAt,desc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("sort"));
    }

    @ParameterizedTest
    @CsvSource({
        "departureDateFrom, +10000-01-01",
        "departureDateTo, 2026-12-01+09:00",
        "requestedAtFrom, 2026-12-01+09:00",
        "requestedAtTo, +999999999-12-31",
        "requestedAtTo, 2026-02-29"
    })
    @WithLoginAdmin
    @DisplayName("날짜 필터는 네 자리 연도의 날짜만 받고 잘못된 칸을 알려 준다")
    void rejectsInvalidDateFilter(String field, String value) throws Exception {
        mockMvc.perform(get(URL).param(field, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains(field)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1"})
    @WithLoginAdmin
    @DisplayName("상품 번호가 양수가 아니면 거절한다")
    void rejectsNonPositiveProductId(String productId) throws Exception {
        mockMvc.perform(get(URL).param("productId", productId))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("productId"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("저장한 고객 예약·여행자·첫 이력을 확인하고 같은 예약번호를 관리자 목록에서 조회한다")
    void savedWebReservationAppearsInList() throws Exception {
        Long id = transaction.execute(status -> {
            long reservationId = reservationService.saveReservation(webReservation());
            reservationService.saveInitialStatusHistory(reservationId);
            return reservationId;
        });

        assertThat(jdbc.queryForList("select price from reservation_traveler where reservation_id = ? order by price",
                Long.class, id)).containsExactly(50000L, 500000L);
        assertThat(jdbc.queryForList("select email from reservation_traveler where reservation_id = ? order by price",
                String.class, id)).containsExactly(null, "adult@example.test");
        var history = jdbc.queryForMap("""
                select field, from_value, to_value, changed_by_type, changed_by_id
                from reservation_status_history where reservation_id = ?
                """, id);
        assertThat(history).containsEntry("field", "STATUS").containsEntry("from_value", null)
                .containsEntry("to_value", "REQUESTED").containsEntry("changed_by_type", "CUSTOMER")
                .containsEntry("changed_by_id", null);
        mockMvc.perform(get(URL).param("q", RESERVATION_NO)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].reservationNo").value(RESERVATION_NO))
                .andExpect(jsonPath("$.data.content[0].requestedAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data.content[0].paxAdult").value(1))
                .andExpect(jsonPath("$.data.content[0].paxChild").value(0))
                .andExpect(jsonPath("$.data.content[0].paxInfant").value(1))
                .andExpect(jsonPath("$.data.content[0].totalAmount").value(550000))
                .andExpect(jsonPath("$.data.content[0].status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.content[0].paymentStatus").value("UNPAID"))
                .andExpect(jsonPath("$.data.content[0].channel").value("WEB"));
    }

    @Test
    @DisplayName("중복 첫 이력이 거절되면 예약·여행자·첫 이력이 함께 롤백된다")
    void rollsBackTogether() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            long id = reservationService.saveReservation(webReservation());
            reservationService.saveInitialStatusHistory(id);
            reservationService.saveInitialStatusHistory(id);
        })).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("select count(*) from reservation where reservation_no = ?", Long.class,
                RESERVATION_NO)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from reservation_traveler", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from reservation_status_history", Long.class)).isZero();
    }

    @Test
    @DisplayName("저장 메서드는 고객 신청 트랜잭션에 참여해야 한다")
    void needsCallerTransaction() {
        assertThatThrownBy(() -> reservationService.saveReservation(webReservation()))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> reservationService.saveInitialStatusHistory(7101))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    /** 고객 신청 서비스가 가격 계산을 마쳤을 때 넘기는 가짜 예약 값. */
    private static ReservationSaveCommand webReservation() {
        return new ReservationSaveCommand(RESERVATION_NO, 1011, PaymentPlan.FULL,
                "가짜 예약자", "01099991234", "booker@example.test", 550000, 100000,
                Instant.parse("2026-12-01T14:59:59Z"), null, null, false,
                List.of(new Traveler(AgeType.ADULT, "가짜 여행자", LocalDate.of(1985, 3, 2), Gender.FEMALE,
                                "01099991234", "adult@example.test", 500000),
                        new Traveler(AgeType.INFANT, "가짜 유아", LocalDate.of(2025, 5, 1), Gender.MALE,
                                "01099991234", null, 50000)), 2);
    }
}
