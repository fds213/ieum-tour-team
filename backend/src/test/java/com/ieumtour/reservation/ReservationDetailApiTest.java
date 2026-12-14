package com.ieumtour.reservation;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.support.MovableClockConfig;
import com.ieumtour.support.MovableClockConfig.MovableClock;
import com.ieumtour.support.TestcontainersConfig;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import({TestcontainersConfig.class, MovableClockConfig.class})
@Sql({"/product/fixtures.sql", "/reservation/list-fixtures.sql"})
@Transactional
class ReservationDetailApiTest {

    private static final String URL = "/api/reservations/{reservationNo}";
    private static final String TOKEN_HEADER = "X-Reservation-Token";
    private static final String RESERVATION_NO = "IE-261201-TESTAA";

    @Autowired MockMvc mvc;
    @Autowired ReservationAccessStore accessStore;
    @Autowired MovableClock clock;
    @Autowired JdbcTemplate jdbc;

    @BeforeEach
    void resetClock() {
        clock.reset();
    }

    @Test
    @DisplayName("유효한 토큰으로 상세를 조회하면 연락처를 가리고 여행자를 연령·신청 순서로 돌려준다")
    void readsOwnReservation() throws Exception {
        jdbc.update("update travel_product set cancel_policy_html = '<p>표준약관</p>' where id = 101");
        jdbc.update("""
                insert into reservation_traveler (reservation_id, age_type, name, birth_date, gender, phone, email, price)
                values (7101, 'INFANT', '유아', '2025-05-01', 'FEMALE', '01012345678', 'child@example.test', 50000),
                       (7101, 'ADULT', '성인 하나', '1985-03-02', 'FEMALE', '01012345678', 'first@example.test', 489000),
                       (7101, 'ADULT', '성인 둘', '1983-07-19', 'MALE', '01012345678', null, 489000)
                """);

        detail("  ie-261201-testaa  ", accessStore.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.reservationNo").value(RESERVATION_NO))
                .andExpect(jsonPath("$.data.id").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.data.status").value("REQUESTED"))
                .andExpect(jsonPath("$.data.cancelable").value(true))
                .andExpect(jsonPath("$.data.requestedAt").value("2026-12-01T00:00:00+09:00"))
                .andExpect(jsonPath("$.data.departure.id").value(1011))
                .andExpect(jsonPath("$.data.departure.productName").value("제주 오름 3일"))
                .andExpect(jsonPath("$.data.departure.thumbnailUrl").value("https://cdn.test/101/t1.jpg"))
                .andExpect(jsonPath("$.data.departure.returnDate").value("2026-12-12"))
                .andExpect(jsonPath("$.data.bookerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.data.bookerEmail").value("li***@example.test"))
                .andExpect(jsonPath("$.data.travelers[*].name", contains("성인 하나", "성인 둘", "유아")))
                .andExpect(jsonPath("$.data.travelers[0].price").value(489000))
                .andExpect(jsonPath("$.data.travelers[0].birthDate").value("1985-03-02"))
                .andExpect(jsonPath("$.data.travelers[*].phone").doesNotExist())
                .andExpect(jsonPath("$.data.travelers[*].email").doesNotExist())
                .andExpect(jsonPath("$.data.paidAmount").value(0))
                .andExpect(jsonPath("$.data.payments").isEmpty())
                .andExpect(jsonPath("$.data.options").isEmpty())
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value("FULL"))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(1028000))
                .andExpect(jsonPath("$.data.nextPayment.dueAt").value("2026-12-03T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.cancelPolicyHtml").value("<p>표준약관</p>"));
    }

    @Test
    @DisplayName("확정된 예약에서 예약금 방식을 골랐으면 저장된 예약금과 첫 입금 기한을 안내한다")
    void readsDepositInstruction() throws Exception {
        jdbc.update("""
                update reservation set payment_plan = 'DEPOSIT', balance_due_at = '2026-12-05 23:59:59+09',
                    status = 'CONFIRMED', confirmed_at = '2026-12-01 10:30:00+09', booker_email = 'ab@example.test'
                where id = 7101
                """);

        detail(RESERVATION_NO, accessStore.issue(7101).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelable").value(true))
                .andExpect(jsonPath("$.data.confirmedAt").value("2026-12-01T10:30:00+09:00"))
                .andExpect(jsonPath("$.data.bookerEmail").value("a***@example.test"))
                .andExpect(jsonPath("$.data.balanceDueAt").value("2026-12-05T23:59:59+09:00"))
                .andExpect(jsonPath("$.data.nextPayment.paymentType").value("DEPOSIT"))
                .andExpect(jsonPath("$.data.nextPayment.amount").value(200000))
                .andExpect(jsonPath("$.data.nextPayment.dueAt").value("2026-12-03T23:59:59+09:00"));
    }

    @Test
    @DisplayName("취소 접수 시각과 사유를 보여주고 입금이나 취소를 다시 안내하지 않는다")
    void readsCancellation() throws Exception {
        jdbc.update("""
                update reservation set cancel_requested_at = '2026-12-02 10:00:00+09',
                    cancel_reason = '일정 변경', payment_status = 'UNPAID' where id = 7103
                """);

        detail("IE-261201-TESTCC", accessStore.issue(7103).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cancelRequestedAt").value("2026-12-02T10:00:00+09:00"))
                .andExpect(jsonPath("$.data.cancelReason").value("일정 변경"))
                .andExpect(jsonPath("$.data.cancelable").value(false))
                .andExpect(jsonPath("$.data.nextPayment").value(nullValue()));
    }

    @Test
    @DisplayName("입금 기록이 없는 예약금 입금 상태에서는 잔금 금액을 추정해 안내하지 않는다")
    void omitsBalanceWithoutPaymentRecords() throws Exception {
        detail("IE-261201-TESTBB", accessStore.issue(7102).token())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.nextPayment").value(nullValue()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "invalid-test-token")
    @DisplayName("토큰이 없거나 틀리면 같은 403으로 거절한다")
    void deniesMissingOrInvalidToken(String token) throws Exception {
        assertDenied(detail(RESERVATION_NO, token));
    }

    @Test
    @DisplayName("발급 후 정확히 30분이 지나면 같은 403으로 거절한다")
    void deniesExpiredToken() throws Exception {
        String token = accessStore.issue(7101).token();
        clock.advance(Duration.ofMinutes(30));
        assertDenied(detail(RESERVATION_NO, token));
    }

    @ParameterizedTest
    @ValueSource(strings = {"IE-261201-TESTBB", "IE-261201-AAAAAA"})
    @DisplayName("같은 토큰으로 남의 예약이나 없는 예약을 요청해도 구분 없이 403을 돌려준다")
    void deniesOtherOrUnknownReservation(String number) throws Exception {
        assertDenied(detail(number, accessStore.issue(7101).token()));
    }

    private ResultActions detail(String number, String token) throws Exception {
        var request = get(URL, number);
        if (token != null) {
            request.header(TOKEN_HEADER, token);
        }
        return mvc.perform(request);
    }

    private static void assertDenied(ResultActions result) throws Exception {
        result.andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.error.code").value("RESERVATION_ACCESS_DENIED"))
                .andExpect(jsonPath("$.error.message").value("조회 확인이 끝났습니다. 다시 확인해 주세요."));
    }
}
