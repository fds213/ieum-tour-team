package com.ieumtour.product;

import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.repository.DepartureRosterRepository;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** 출발건 상세·명단(A-23): 명단·합계(/roster)와 예약 목록(/reservations). 출발건 1019에 예약 다섯(활성 셋). */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/fixtures.sql", "/product/roster-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminDepartureRosterApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    PlatformTransactionManager transactionManager;

    /** 조회 사이에 다른 관리자가 끝낸 변경을 끼워 넣으려고 감싼다. 끼우지 않은 시험에서는 실제 메서드 그대로 돈다. */
    @MockitoSpyBean
    DepartureRosterRepository rosterRepository;

    @Test
    @DisplayName("명단을 읽은 뒤 다른 관리자가 예약을 취소완료로 바꿔도 같은 응답의 합계는 명단과 같은 시점(예약 셋·여행자 다섯)으로 센다")
    void rosterReadsOneSnapshot() throws Exception {
        // 준비: 명단을 읽은 뒤 합계를 내기 직전에 취소요청 예약 8005(여행자 1명)를 다른 트랜잭션에서 취소완료로 바꾸고 커밋한다
        doAnswer(call -> {
            commitElsewhere("update reservation set status = 'CANCELLED' where id = 8005");
            return callReal(call);
        }).when(rosterRepository).sumActive(anyLong(), any());

        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.summary.travelerCount").value(5))
                .andExpect(jsonPath("$.data.summary.reservationCount").value(3))
                .andExpect(jsonPath("$.data.summary.totalAmount").value(2_026_000));

        // 다시 읽으면 바뀐 뒤의 값(예약 둘·여행자 넷)으로 맞는다
        doAnswer(this::callReal).when(rosterRepository).sumActive(anyLong(), any());
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.summary.travelerCount").value(4))
                .andExpect(jsonPath("$.data.summary.reservationCount").value(2));
    }

    @Test
    @DisplayName("예약 목록을 읽은 뒤 다른 관리자가 잔금을 넣고 결제완료로 바꿔도 같은 응답의 받은 돈은 결제상태와 같은 시점(200,000원·잔금대기)이다")
    void reservationsReadOneSnapshot() throws Exception {
        // 준비: 예약 목록을 읽은 뒤 입금을 합하기 직전에 8001에 잔금 778,000원을 넣고 결제완료로 바꿔 커밋한다
        doAnswer(call -> {
            commitElsewhere(
                    "insert into payment (reservation_id, payment_type, method, amount, depositor_name, paid_at)"
                            + " values (8001, 'BALANCE', 'BANK_TRANSFER', 778000, '김이음', '2026-11-30 12:00:00+09')",
                    "update reservation set payment_status = 'PAID' where id = 8001");
            return callReal(call);
        }).when(rosterRepository).sumPaidByReservation(any(), any());

        mockMvc.perform(get("/api/admin/departures/1019/reservations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(8001))
                .andExpect(jsonPath("$.data.content[0].paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.content[0].paidAmount").value(200_000));
    }

    /** 감싼 실제 Repository(Spring Data 프록시)로 넘긴다 — 인터페이스라 callRealMethod는 못 쓰고, 끼우지 않은 호출이 쓰는 기본 답(실제로 넘기기)을 부른다. */
    private Object callReal(InvocationOnMock call) throws Throwable {
        return Mockito.mockingDetails(rosterRepository).getMockCreationSettings().getDefaultAnswer().answer(call);
    }

    /** 조회 중인 트랜잭션과 다른 연결에서 SQL을 돌리고 바로 커밋한다(다른 관리자의 처리 흉내). */
    private void commitElsewhere(String... sqls) {
        TransactionTemplate other = new TransactionTemplate(transactionManager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        other.executeWithoutResult(status -> {
            for (String sql : sqls) {
                jdbcTemplate.update(sql);
            }
        });
    }

    @Test
    @DisplayName("명단은 취소완료·예약불가를 뺀 여행자 전체를 신청 시각 → 예약 번호 → 여행자 번호 순으로, 다른 출발건 여행자는 넣지 않는다")
    void travelers() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.departureId").value(1019))
                .andExpect(jsonPath("$.data.travelers[*].name", contains("김이음", "김하늘", "정요청", "이바다", "이솔")))
                .andExpect(jsonPath("$.data.travelers[4].reservationId").value(8003))
                .andExpect(jsonPath("$.data.travelers[4].reservationNo").value("IE-261126-ROSTA3"))
                .andExpect(jsonPath("$.data.travelers[4].ageType").value("CHILD"))
                .andExpect(jsonPath("$.data.travelers[4].birthDate").value("2018-05-05"))
                .andExpect(jsonPath("$.data.travelers[4].gender").value("FEMALE"))
                .andExpect(jsonPath("$.data.travelers[0].phone").doesNotExist());
    }

    @Test
    @DisplayName("합계는 활성 예약 셋만 한 번씩 더한다 — 여행자가 둘인 예약의 총액도 한 번")
    void summary() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.summary.reservationCount").value(3))
                .andExpect(jsonPath("$.data.summary.travelerCount").value(5))
                .andExpect(jsonPath("$.data.summary.totalAmount").value(2_026_000));
    }

    @Test
    @DisplayName("받은 돈은 정정한 입금을 빼고 추가요금을 포함한다 — 여행자 둘·입금 둘인 예약도 한 번씩, 취소 예약·다른 출발건 입금은 합계에 없다")
    void paidSummary() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.summary.paidAmount").value(205_000))
                .andExpect(jsonPath("$.data.summary.extraPaidAmount").value(5_000));
    }

    @Test
    @DisplayName("예약 줄마다 받은 돈·추가요금 — 정정분은 빠지고, 취소 예약의 지난 입금은 그 줄에 남고, 입금이 없으면 0")
    void paidPerReservation() throws Exception {
        // 순서 8001, 8005, 8002, 8003, 8004
        mockMvc.perform(get("/api/admin/departures/1019/reservations"))
                .andExpect(jsonPath("$.data.content[*].paidAmount", contains(200_000, 0, 200_000, 5_000, 0)))
                .andExpect(jsonPath("$.data.content[*].extraPaidAmount", contains(0, 0, 0, 5_000, 0)));
    }

    @Test
    @DisplayName("예약이 없는 출발건은 빈 명단과 0 합계, 없는 출발건은 두 주소 모두 404 DEPARTURE_NOT_FOUND")
    void emptyAndNotFound() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1013/roster"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.travelers").isEmpty())
                .andExpect(jsonPath("$.data.summary.reservationCount").value(0))
                .andExpect(jsonPath("$.data.summary.travelerCount").value(0))
                .andExpect(jsonPath("$.data.summary.totalAmount").value(0))
                .andExpect(jsonPath("$.data.summary.paidAmount").value(0));
        mockMvc.perform(get("/api/admin/departures/1013/reservations"))
                .andExpect(jsonPath("$.data.content").isEmpty())
                .andExpect(jsonPath("$.data.page.totalElements").value(0));
        mockMvc.perform(get("/api/admin/departures/999999/roster"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
        mockMvc.perform(get("/api/admin/departures/999999/reservations"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("DEPARTURE_NOT_FOUND"));
    }

    @Test
    @DisplayName("예약 목록은 취소완료·예약불가까지 신청 시각 → 번호 순으로 담고, 예약자 휴대폰은 가린다")
    void reservations() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/reservations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", contains(8001, 8005, 8002, 8003, 8004)))
                .andExpect(jsonPath("$.data.content[0].reservationNo").value("IE-261124-ROSTA1"))
                .andExpect(jsonPath("$.data.content[0].requestedAt").value("2026-11-24T10:00:12+09:00"))
                .andExpect(jsonPath("$.data.content[0].bookerName").value("김이음"))
                .andExpect(jsonPath("$.data.content[0].bookerPhone").value("010-****-5678"))
                .andExpect(jsonPath("$.data.content[3].bookerPhone").value("010-****-9012"))
                .andExpect(jsonPath("$.data.content[0].paxAdult").value(2))
                .andExpect(jsonPath("$.data.content[0].status").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.content[0].paymentStatus").value("DEPOSIT_PAID"))
                .andExpect(jsonPath("$.data.content[0].totalAmount").value(978000))
                .andExpect(jsonPath("$.data.content[0].bookerEmail").doesNotExist())
                .andExpect(jsonPath("$.data.page.size").value(20))
                .andExpect(jsonPath("$.data.page.totalElements").value(5));
    }

    @Test
    @DisplayName("둘째 쪽을 불러도 그 쪽 예약만 바뀌고, 명단·합계는 출발건 전체 그대로다")
    void secondPage() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("page", "1").param("size", "2"))
                .andExpect(jsonPath("$.data.content[*].id", contains(8002, 8003)))
                .andExpect(jsonPath("$.data.page.number").value(1))
                .andExpect(jsonPath("$.data.page.totalElements").value(5))
                .andExpect(jsonPath("$.data.page.totalPages").value(3));
        mockMvc.perform(get("/api/admin/departures/1019/roster"))
                .andExpect(jsonPath("$.data.travelers.length()").value(5))
                .andExpect(jsonPath("$.data.summary.reservationCount").value(3));
    }

    @Test
    @DisplayName("sort를 보내거나 size가 100을 넘거나 page가 음수면 400 INVALID_INPUT")
    void invalidPaging() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("sort", "requestedAt,desc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", contains("sort")));
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        mockMvc.perform(get("/api/admin/departures/1019/reservations").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 두 주소 모두 401")
    void anonymous() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/departures/1019/reservations")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("관리자 권한이 없으면 두 주소 모두 403")
    void customer() throws Exception {
        mockMvc.perform(get("/api/admin/departures/1019/roster")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/departures/1019/reservations")).andExpect(status().isForbidden());
    }
}
