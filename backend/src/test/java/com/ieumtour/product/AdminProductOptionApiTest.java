package com.ieumtour.product;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.product.dto.AdminSingleRoomOptionRequest;
import com.ieumtour.product.service.ProductOptionService;
import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.math.BigDecimal;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.Sql.ExecutionPhase;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Sql({"/member/fixtures.sql", "/product/itinerary-fixtures.sql"})
@Sql(scripts = {"/product/cleanup.sql", "/member/cleanup.sql"}, executionPhase = ExecutionPhase.AFTER_TEST_METHOD)
@WithLoginAdmin
class AdminProductOptionApiTest {

    private static final String OPTION_URL = "/api/admin/products/{id}/single-room-option";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ProductOptionService optionService;

    @Test
    @DisplayName("미설정 조회는 null이며 무료 옵션을 숨기고 다시 노출해도 번호와 작성자가 유지된다")
    void retainsOptionId() throws Exception {
        mockMvc.perform(get(OPTION_URL, 201))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());

        save(201, """
                {"name":"  1인실 추가  ","price":0,"visible":true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("1인실 추가"))
                .andExpect(jsonPath("$.data.price").value(0));
        long optionId = optionService.findSingleRoomOption(201).orElseThrow().optionId();

        save(201, """
                {"name":"1인실 추가","price":0,"visible":false}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.optionId").value(optionId))
                .andExpect(jsonPath("$.data.visible").value(false));
        assertThat(optionService.findSingleRoomOption(201)).isEmpty();
        mockMvc.perform(get(OPTION_URL, 201))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visible").value(false));

        save(201, """
                {"name":"1인실 추가","price":50000,"visible":true}
                """)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.optionId").value(optionId))
                .andExpect(jsonPath("$.data.price").value(50000));
        assertThat(optionService.findSingleRoomOption(201).orElseThrow().optionId()).isEqualTo(optionId);
        assertThat(jdbc.queryForList("select created_by from product_option where product_id = 201", Long.class))
                .containsExactly(9001L);
        assertThat(jdbc.queryForObject("select updated_by from travel_product where id = 201", Long.class))
                .isEqualTo(9001L);
    }

    @Test
    @DisplayName("보관 상품은 기존 옵션을 조회할 수 있지만 저장하면 409로 거절된다")
    void rejectsArchivedWrite() throws Exception {
        String request = """
                {"name":"1인실 추가","price":0,"visible":true}
                """;
        save(201, request).andExpect(status().isOk());
        jdbc.update("update travel_product set status = 'ARCHIVED', visible = false where id = 201");

        mockMvc.perform(get(OPTION_URL, 201))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("1인실 추가"));
        save(201, request)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_INVALID_STATUS"));
    }

    @Test
    @DisplayName("상품 번호가 0 이하면 400이고 없는 상품은 404다")
    void validatesProductId() throws Exception {
        mockMvc.perform(get(OPTION_URL, 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("id"));
        mockMvc.perform(get(OPTION_URL, 999))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    @WithAnonymousUser
    @DisplayName("로그인하지 않으면 관리자 옵션을 조회하거나 저장할 수 없다")
    void requiresAdminSession() throws Exception {
        mockMvc.perform(get(OPTION_URL, 201)).andExpect(status().isUnauthorized());
        save(201, """
                {"name":"1인실 추가","price":1,"visible":true}
                """).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "0.5", "100000001", "9223372036854775808", "null"})
    @DisplayName("음수와 소수, 1억 원 초과, 누락 금액에 price 칸 오류를 돌려준다")
    void rejectsInvalidPrice(String price) throws Exception {
        save(201, """
                {"name":"1인실 추가","price":%s,"visible":true}
                """.formatted(price))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("price"));
    }

    @Test
    @DisplayName("1인실 요금 상한인 1억 원은 반올림 없이 저장된다")
    void retainsExactPrice() throws Exception {
        save(201, """
                {"name":"1인실 추가","price":100000000,"visible":true}
                """).andExpect(status().isOk());
        assertThat(optionService.findSingleRoomOption(201).orElseThrow().price()).isEqualTo(100_000_000L);
    }

    @Test
    @DisplayName("두 관리자가 처음 설정을 동시에 저장해도 번호 하나에 두 요청이 반영된다")
    void serializesConcurrentCreation() throws Exception {
        AdminSingleRoomOptionRequest first = new AdminSingleRoomOptionRequest("첫 설정", BigDecimal.ZERO, true);
        AdminSingleRoomOptionRequest second = new AdminSingleRoomOptionRequest("둘째 설정", BigDecimal.ONE, false);
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var firstResult = executor.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return optionService.saveSingleRoomOption(201, first, 9001);
            });
            var secondResult = executor.submit(() -> {
                assertThat(start.await(5, TimeUnit.SECONDS)).isTrue();
                return optionService.saveSingleRoomOption(201, second, 9002);
            });
            start.countDown();
            long optionId = firstResult.get(10, TimeUnit.SECONDS).optionId();
            assertThat(secondResult.get(10, TimeUnit.SECONDS).optionId()).isEqualTo(optionId);
            assertThat(jdbc.queryForList("select id from product_option where product_id = 201", Long.class))
                    .containsExactly(optionId);
        }
    }

    /** 공통 관리자 CSRF 규칙으로 A-15에 저장한다. */
    private ResultActions save(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, put(OPTION_URL, id))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
