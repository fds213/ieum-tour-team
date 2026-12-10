package com.ieumtour.reservation;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.reservation.service.ReservationAccessStore;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 비회원 예약 조회 확인 API(C-12). 시계 2026-12-01 12:00. 실패 횟수는 메모리에 남으므로 시험마다 다른 예약번호를 쓴다. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql(scripts = "/reservation/apply-fixtures.sql", executionPhase = BEFORE_TEST_METHOD)
@Sql(scripts = {"/product/cleanup.sql", "/reservation/apply-cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
class ReservationLookupApiTest {

    private static final String PHONE = "010-1234-5678";
    private static final String WRONG_PHONE = "010-0000-0000";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ReservationAccessStore accessStore;

    @Test
    @DisplayName("예약번호와 휴대폰이 맞으면 정리한 예약번호와 그 예약에 쓸 수 있는 토큰(30분)을 돌려준다")
    void issuesToken() throws Exception {
        String no = apply();

        String body = lookup("  " + no.toLowerCase() + " ", PHONE)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reservationNo").value(no))
                .andExpect(jsonPath("$.data.accessExpiresAt").value("2026-12-01T12:30:00+09:00"))
                .andReturn().getResponse().getContentAsString();

        long id = jdbc.queryForObject("select id from reservation where reservation_no = ?", Long.class, no);
        assertThat(accessStore.verify(JsonPath.read(body, "$.data.accessToken"), id)).isTrue();
    }

    @Test
    @DisplayName("틀린 휴대폰과 없는 예약번호는 같은 404 RESERVATION_LOOKUP_FAILED다")
    void sameFailureForWrongPhoneAndUnknownNo() throws Exception {
        String no = apply();

        for (ResultActions result : List.of(lookup(no, WRONG_PHONE), lookup("IE-261201-NONE22", PHONE))) {
            result.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("RESERVATION_LOOKUP_FAILED"))
                    .andExpect(jsonPath("$.data.accessToken").doesNotExist());
        }
    }

    @Test
    @DisplayName("대소문자·앞뒤 빈칸만 다른 번호로 5번 틀리면 잠기고, 맞는 휴대폰으로도 429이며 토큰이 없다")
    void locksAcrossSpellings() throws Exception {
        String no = apply();
        String lower = no.toLowerCase();

        for (String spelling : List.of(no, lower, " " + no, no + " ", " " + lower + " ")) {
            lookup(spelling, WRONG_PHONE).andExpect(status().isNotFound());
        }

        lookup(no, PHONE)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RESERVATION_LOOKUP_LIMITED"))
                .andExpect(jsonPath("$.data.accessToken").doesNotExist());
    }

    @Test
    @DisplayName("같은 번호에 틀린 요청 20개를 한꺼번에 보내도 실제 확인(404)은 5번이고 나머지는 429다")
    void checksOnlyFiveWhenConcurrent() throws Exception {
        String no = apply();
        Callable<Integer> attempt = () -> lookup(no, WRONG_PHONE).andReturn().getResponse().getStatus();

        List<Integer> statuses = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(20)) {
            for (Future<Integer> future : pool.invokeAll(Collections.nCopies(20, attempt))) {
                statuses.add(future.get());
            }
        }

        assertThat(Collections.frequency(statuses, 404)).isEqualTo(5);
        assertThat(Collections.frequency(statuses, 429)).isEqualTo(15);
    }

    @ParameterizedTest
    @CsvSource({
            "'', 010-1234-5678, reservationNo",
            "IE-261201_ABCDEF, 010-1234-5678, reservationNo",
            "IE-261201-ABCDEFG, 010-1234-5678, reservationNo",
            "IE-, 010-1234-5678, reservationNo",
            "IE-261201-ABCDE, 010-1234-5678, reservationNo",
            "IE-261201-ABCDEF, 011-1234-5678, bookerPhone",
            "IE-261201-ABCDEF, '', bookerPhone"
    })
    @DisplayName("예약번호나 휴대폰 형식이 틀리면 400 INVALID_INPUT이고 그 칸을 알려 준다")
    void rejectsInvalidInput(String reservationNo, String phone, String field) throws Exception {
        lookup(reservationNo, phone)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
    }

    /** 예약을 하나 신청하고 예약번호를 돌려준다. */
    private String apply() throws Exception {
        String body = mockMvc.perform(withCsrf(mockMvc, post("/api/reservations")
                        .contentType(MediaType.APPLICATION_JSON).content(ReservationApplyApiTest.VALID)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.reservationNo");
    }

    /** 조회 확인을 부른다. */
    private ResultActions lookup(String reservationNo, String phone) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, post("/api/reservations/lookup")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reservationNo\": \"%s\", \"bookerPhone\": \"%s\"}".formatted(reservationNo, phone))));
    }
}
