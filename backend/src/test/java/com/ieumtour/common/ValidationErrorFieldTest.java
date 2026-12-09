package com.ieumtour.common;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_CLASS;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_CLASS;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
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

    @Test
    @DisplayName("본문 객체 전체에 걸린 검사가 틀리면 파라미터 이름으로 남는다")
    void wholeBodyError() throws Exception {
        save(1, "{\"minPax\":5,\"maxPax\":3,\"items\":[{\"price\":1000}]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("request")))
                .andExpect(jsonPath("$.error.fieldErrors[0].reason").value("최소 인원이 최대 인원보다 큽니다"));
    }

    @Test
    @DisplayName("본문이 목록 그 자체면 칸 이름 앞에 몇 번째 항목인지 붙인다")
    void topLevelListBody() throws Exception {
        mockMvc.perform(withCsrf(mockMvc, put("/api/admin/validation-sample/{id}/items", 1)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"price\":-1},{\"price\":1000},{\"price\":-2}]")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("[0].price", "[2].price")));
    }

    @Test
    @DisplayName("쿼리 값이 틀리면 요청에 쓴 이름 size로 오류가 나온다")
    void namedRequestParam() throws Exception {
        mockMvc.perform(get("/api/admin/validation-sample/size").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("size")));
    }

    @Test
    @DisplayName("주소 값이 틀리면 주소에 붙인 이름 id로 오류가 나온다")
    void namedPathVariable() throws Exception {
        mockMvc.perform(get("/api/admin/validation-sample/{id}", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("id")));
    }

    @Test
    @DisplayName("헤더 값이 틀리면 요청에 쓴 이름 X-Count로 오류가 나온다")
    void namedRequestHeader() throws Exception {
        mockMvc.perform(get("/api/admin/validation-sample/count").header("X-Count", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("X-Count")));
    }

    @Test
    @DisplayName("쿼리 이름을 생략하면 자바 파라미터 이름 page로 오류가 나온다")
    void unnamedRequestParam() throws Exception {
        mockMvc.perform(get("/api/admin/validation-sample/page").param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("page")));
    }

    @Test
    @DisplayName("헤더 이름을 생략하면 자바 파라미터 이름 count로 오류가 나온다")
    void unnamedRequestHeader() throws Exception {
        mockMvc.perform(get("/api/admin/validation-sample/unnamed-header").header("count", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field", containsInAnyOrder("count")));
    }

    @Test
    @DisplayName("주소·쿼리·헤더·본문이 함께 틀리면 네 칸의 이름이 모두 나온다")
    void pathQueryHeaderAndBodyErrors() throws Exception {
        mockMvc.perform(withCsrf(mockMvc, put("/api/admin/validation-sample/{id}/combined", 0)
                        .param("size", "0")
                        .header("X-Count", "0")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"price\":-1}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[*].field",
                        containsInAnyOrder("id", "size", "X-Count", "price")));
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

        /** 본문이 목록 그 자체인 경우. */
        @PutMapping("/api/admin/validation-sample/{id}/items")
        ApiResponse<Void> saveItems(@PathVariable @Positive long id, @RequestBody List<@Valid SampleItem> items) {
            return ApiResponse.ok(null);
        }

        /** 이름을 지정한 쿼리 값을 검사한다. */
        @GetMapping("/api/admin/validation-sample/size")
        ApiResponse<Void> size(@RequestParam("size") @Positive int pageSize) {
            return ApiResponse.ok(null);
        }

        /** 이름을 지정한 주소 값을 검사한다. */
        @GetMapping("/api/admin/validation-sample/{id}")
        ApiResponse<Void> product(@PathVariable("id") @Positive long productId) {
            return ApiResponse.ok(null);
        }

        /** 이름을 지정한 헤더 값을 검사한다. */
        @GetMapping("/api/admin/validation-sample/count")
        ApiResponse<Void> count(@RequestHeader(name = "X-Count") @Positive int count) {
            return ApiResponse.ok(null);
        }

        /** 이름을 생략한 쿼리 값을 검사한다. */
        @GetMapping("/api/admin/validation-sample/page")
        ApiResponse<Void> page(@RequestParam @Positive int page) {
            return ApiResponse.ok(null);
        }

        /** 이름을 생략한 헤더 값을 검사한다. */
        @GetMapping("/api/admin/validation-sample/unnamed-header")
        ApiResponse<Void> unnamedHeader(@RequestHeader @Positive int count) {
            return ApiResponse.ok(null);
        }

        /** 한 요청의 주소·쿼리·헤더 값과 본문을 함께 검사한다. */
        @PutMapping("/api/admin/validation-sample/{id}/combined")
        ApiResponse<Void> combined(
                @PathVariable(name = "id") @Positive long productId,
                @RequestParam(name = "size") @Positive int pageSize,
                @RequestHeader("X-Count") @Positive int count,
                @Valid @RequestBody SampleItem item) {
            return ApiResponse.ok(null);
        }
    }

    @PaxRange
    record SampleRequest(@NotNull Integer minPax, Integer maxPax, @NotNull List<@Valid SampleItem> items) {}

    /** 본문 객체 전체에 거는 검사: 최소 인원이 최대 인원보다 크면 안 된다. */
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = PaxRangeValidator.class)
    @interface PaxRange {
        String message() default "최소 인원이 최대 인원보다 큽니다";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    /** {@link PaxRange}를 확인한다. */
    static class PaxRangeValidator implements ConstraintValidator<PaxRange, SampleRequest> {

        /** 두 값이 다 있을 때만 크기를 견준다. */
        @Override
        public boolean isValid(SampleRequest value, ConstraintValidatorContext context) {
            return value.minPax() == null || value.maxPax() == null || value.minPax() <= value.maxPax();
        }
    }

    record SampleItem(@PositiveOrZero long price) {}
}
