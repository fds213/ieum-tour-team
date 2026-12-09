package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.dto.AdminDepartureStatusRequest;
import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.product.service.AdminDepartureService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** 출발건 상태 바꾸기(A-20, PATCH …/status). 상태를 바꾸므로 시험마다 데이터를 새로 넣고 지운다. 시계 2026-12-01 12:00. */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureStatusApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    AdminDepartureService adminDepartureService;

    @Autowired
    JdbcTemplate jdbcTemplate;

    /** id 출발건에 {fromStatus, status}를 PATCH로 보낸다. */
    ResultActions change(long id, String fromStatus, String status) throws Exception {
        String body = "{\"fromStatus\":\"" + fromStatus + "\",\"status\":\"" + status + "\"}";
        return mockMvc.perform(withCsrf(mockMvc, patch("/api/admin/departures/" + id + "/status")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** 출발건 하나의 지금 상태를 API로 읽어 확인한다. */
    void expectStatus(long id, String expected) throws Exception {
        mockMvc.perform(get("/api/admin/departures/" + id))
                .andExpect(jsonPath("$.data.status").value(expected));
    }

    @Test
    @DisplayName("허용한 방향은 바뀐다 — 모객중→출발확정, 준비중→모객중, 예약마감→모객중")
    void allowed() throws Exception {
        change(1011, "OPEN", "GUARANTEED")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());
        expectStatus(1011, "GUARANTEED");

        change(1018, "READY", "OPEN").andExpect(status().isOk());
        expectStatus(1018, "OPEN");

        change(1013, "CLOSED", "OPEN").andExpect(status().isOk());
        expectStatus(1013, "OPEN");
    }

    @Test
    @DisplayName("허용하지 않은 방향·같은 상태·지난 출발건·화면이 본 상태와 다름은 409 DEPARTURE_INVALID_STATUS, 상태는 그대로")
    void rejected() throws Exception {
        String[][] cases = {
                {"1012", "GUARANTEED", "OPEN"},   // 출발확정 → 모객중: 표에 없음
                {"1011", "OPEN", "OPEN"},         // 같은 상태
                {"1016", "OPEN", "CLOSED"},       // 출발일 11-30, 이미 지남
                {"1011", "GUARANTEED", "CLOSED"}}; // 화면은 출발확정으로 봤지만 실제는 모객중
        for (String[] c : cases) {
            change(Long.parseLong(c[0]), c[1], c[2])
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("DEPARTURE_INVALID_STATUS"));
        }
        expectStatus(1011, "OPEN");
        expectStatus(1012, "GUARANTEED");
    }

    @Test
    @DisplayName("바꿀 상태가 모객중·출발확정·예약마감이 아니거나 fromStatus가 비면 400, 없는 출발건은 404")
    void badRequest() throws Exception {
        change(1011, "OPEN", "CANCELLED").andExpect(status().isBadRequest())       // 행사취소는 A-24로만
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("status")));
        change(9999, "OPEN", "READY").andExpect(status().isBadRequest());         // 잠그기 전에 본다 — 없는 출발건이어도 400
        change(1011, "OPEN", "HELLO").andExpect(status().isBadRequest());
        mockMvc.perform(withCsrf(mockMvc, patch("/api/admin/departures/1011/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CLOSED\"}")))
                .andExpect(status().isBadRequest());
        change(9999, "OPEN", "CLOSED").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @Test
    @DisplayName("두 관리자가 같은 출발건을 동시에(모객중→출발확정, 모객중→마감) 바꾸면 한 사람만 바뀌고 나머지는 409")
    void concurrent() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Future<Boolean>> results = new ArrayList<>();
        for (DepartureStatus next : List.of(DepartureStatus.GUARANTEED, DepartureStatus.CLOSED)) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    adminDepartureService.changeStatus(
                            1011, new AdminDepartureStatusRequest(DepartureStatus.OPEN, next));
                    return true;
                } catch (BusinessException e) {
                    return false;
                }
            }));
        }
        start.countDown();   // 두 스레드를 한꺼번에 출발시킨다
        int success = 0;
        for (Future<Boolean> r : results) {
            if (r.get()) {
                success++;
            }
        }
        pool.shutdown();
        assertThat(success).isEqualTo(1);
    }

    @Test
    @DisplayName("출발일이 지나도 준비중·행사취소는 DEPARTED가 아니라 칸 값 그대로 보이고, 그 상태로 거를 수 있다")
    void pastNotRun() throws Exception {
        // 1016번: 출발일 11-30(지남). 상태 칸만 바꿔 본다 — 시험이 끝나면 cleanup.sql이 지운다
        for (String raw : new String[] {"READY", "CANCELLED"}) {
            jdbcTemplate.update("update travel_departure set status = ? where id = 1016", raw);

            mockMvc.perform(get("/api/admin/departures?productId=101&month=2026-11"))
                    .andExpect(jsonPath("$.data[0].status").value(raw));
            mockMvc.perform(get("/api/admin/departures?productId=101&month=2026-11&status=DEPARTED"))
                    .andExpect(jsonPath("$.data").isEmpty());
            mockMvc.perform(get("/api/admin/departures?productId=101&month=2026-11&status=" + raw))
                    .andExpect(jsonPath("$.data[0].id").value(1016));
            expectStatus(1016, raw);
        }
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 401")
    void anonymous() throws Exception {
        change(1011, "OPEN", "CLOSED").andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 403이고 상태는 그대로")
    void customer() throws Exception {
        change(1011, "OPEN", "CLOSED").andExpect(status().isForbidden());
        assertThat(jdbcTemplate.queryForObject("select status from travel_departure where id = 1011", String.class))
                .isEqualTo("OPEN");
    }
}
