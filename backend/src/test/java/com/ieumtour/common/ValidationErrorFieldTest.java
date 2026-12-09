package com.ieumtour.common;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 입력값 검사 오류의 칸 이름(이슈 #188). 주소 번호에 {@code @Positive}가 붙은 메서드는 본문 검사 실패도 메서드 검사로 함께
 * 오는데, 그때도 {@code fieldErrors}의 칸 이름은 본문의 칸 이름이어야 화면이 칸 옆에 오류를 띄운다.
 *
 * <p>영역 API에 기대지 않도록 시험 안에서만 쓰는 주소를 둔다 — 수정 API(A-11·A-16·A-21)와 같은 모양(주소 번호 검사 + 본문 검사).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, ValidationErrorFieldTest.SampleController.class})
@Sql(scripts = "/member/fixtures.sql", executionPhase = BEFORE_TEST_CLASS)
@Sql(scripts = "/member/cleanup.sql", executionPhase = AFTER_TEST_CLASS)
@WithLoginAdmin
class ValidationErrorFieldTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("주소 번호가 맞고 본문 칸이 빠지면 칸 이름은 본문의 칸 이름이다")
    void missingBodyField() throws Exception {
        save(1, "{\"items\":[{\"price\":1000}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("minPax")));
    }

    @Test
    @DisplayName("목록 안의 칸이 틀리면 칸 이름에 몇 번째인지까지 담는다")
    void nestedBodyField() throws Exception {
        save(1, "{\"minPax\":2,\"items\":[{\"price\":1000},{\"price\":-1}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("items[1].price")));
    }

    @Test
    @DisplayName("주소 번호와 본문이 함께 틀리면 주소는 파라미터 이름, 본문은 칸 이름으로 둘 다 나온다")
    void pathAndBodyErrors() throws Exception {
        save(0, "{\"items\":[{\"price\":-1}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field",
                        containsInAnyOrder("id", "minPax", "items[0].price")));
    }

    @Test
    @DisplayName("본문이 맞고 주소 번호만 틀리면 칸 이름은 파라미터 이름이다")
    void pathErrorOnly() throws Exception {
        save(0, "{\"minPax\":2,\"items\":[{\"price\":1000}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("id")));
    }

    /** 시험용 주소에 본문을 보낸다. */
    private ResultActions save(long id, String body) throws Exception {
        return mockMvc.perform(withCsrf(mockMvc, put("/api/admin/validation-sample/{id}", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)));
    }

    /** 수정 API와 같은 모양의 시험용 컨트롤러. 이 시험 문맥에만 등록된다. */
    @TestConfiguration
    @RestController
    static class SampleController {

        /** 주소 번호 검사와 본문 검사를 함께 거친다. */
        @PutMapping("/api/admin/validation-sample/{id}")
        ApiResponse<Void> save(@PathVariable @Positive long id, @Valid @RequestBody SampleRequest request) {
            return ApiResponse.ok(null);
        }
    }

    record SampleRequest(@NotNull Integer minPax, @NotNull List<@Valid SampleItem> items) {}

    record SampleItem(@PositiveOrZero long price) {}
}
