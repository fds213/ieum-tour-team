package com.ieumtour.content;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.persistence.EntityManager;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Transactional
@Sql(scripts = "/member/fixtures.sql", statements = """
        insert into faq (id, category, question, answer_html, display_order, visible, updated_at, created_by)
        values (101, '예약', '첫 질문', '<p>첫 답</p>', 5, true, '2026-12-14 10:00:00.123+09', 9001),
               (102, '환불', '숨긴 질문', '<p>숨긴 답</p>', 30, false, '2026-12-14 10:00:00+09', 9001),
               (103, '환불', '두 번째 질문', '<p>둘째 답</p>', 5, true, '2026-12-14 10:00:00+09', 9001);
        """)
class AdminFaqApiTest {

    private static final String URL = "/api/admin/faqs";
    private static final String OLD_TIME = "2026-12-14T10:00:00+09:00";
    private static final String BODY = """
            {"category":"  예약  ","question":"  새 질문  ","answerHtml":"<p onclick='제거할 속성'>새 답</p>","visible":true}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;
    @Autowired private JsonMapper mapper;

    @Test
    @DisplayName("관리자 API의 조회·저장은 미로그인 401, 일반 사용자 403이다")
    void requiresAdmin() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        create(BODY).andExpect(status().isUnauthorized());
        update(101L, updateBody(OLD_TIME)).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).with(user("고객").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, post(URL).contentType(APPLICATION_JSON).content(BODY))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, put(URL + "/101").contentType(APPLICATION_JSON).content(updateBody(OLD_TIME)))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("관리자라도 CSRF 토큰이 없으면 등록·수정을 거절한다")
    void requiresCsrf() throws Exception {
        mvc.perform(post(URL).contentType(APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
        mvc.perform(put(URL + "/101").contentType(APPLICATION_JSON).content(updateBody(OLD_TIME)))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("숨긴 FAQ도 전체 순서대로 내려주고 수정 시각은 한국 시간 초 단위다")
    void listsAllInDisplayOrder() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", contains(101, 103, 102)))
                .andExpect(jsonPath("$.data[0].updatedAt").value(OLD_TIME))
                .andExpect(jsonPath("$.data[2].visible").value(false))
                .andExpect(jsonPath("$.data[0].displayOrder").doesNotHaveJsonPath());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("등록은 숨긴 FAQ 뒤에 붙이고 공백과 허용하지 않는 HTML 속성을 정리한다")
    void createsAtEnd() throws Exception {
        create(BODY).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.category").value("예약"))
                .andExpect(jsonPath("$.data.question").value("새 질문"))
                .andExpect(jsonPath("$.data.answerHtml").value("<p>새 답</p>"))
                .andExpect(jsonPath("$.data.updatedAt").value("2026-12-01T12:00:00+09:00"));
        assertThat(jdbc.queryForMap("select display_order, created_by, updated_by from faq where question = '새 질문'"))
                .containsEntry("display_order", 31).containsEntry("created_by", 9001L).containsEntry("updated_by", 9001L);
        mvc.perform(get("/api/faqs")).andExpect(jsonPath("$.data[*].question", contains("첫 질문", "두 번째 질문", "새 질문")));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("FAQ가 비어 있으면 빈 배열을 반환하고 첫 숨김 질문은 순서 1로 저장한다")
    void startsAtOne() throws Exception {
        jdbc.update("delete from faq");
        mvc.perform(get(URL)).andExpect(jsonPath("$.data").isEmpty());
        create(mapper.readTree(BODY).asObject().put("visible", false).toString()).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select display_order from faq", Integer.class)).isEqualTo(1);
        mvc.perform(get("/api/faqs")).andExpect(jsonPath("$.data").isEmpty());
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    @WithLoginAdmin
    @DisplayName("필수값·길이·형식 오류나 빈 답에는 해당 칸의 400 오류를 반환한다")
    void rejectsInvalidFields(String field, String jsonValue) throws Exception {
        var body = mapper.readTree(BODY).asObject();
        if (jsonValue == null) body.remove(field);
        else body.set(field, mapper.readTree(jsonValue));
        create(body.toString()).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
        assertThat(jdbc.queryForObject("select count(*) from faq", Long.class)).isEqualTo(3L);
    }

    static Stream<Arguments> invalidFields() {
        return Stream.of(
                Arguments.of("category", "\"   \""), Arguments.of("category", "\"" + "가".repeat(51) + "\""),
                Arguments.of("question", "\"" + "가".repeat(301) + "\""),
                Arguments.of("visible", null), Arguments.of("visible", "\"false\""),
                Arguments.of("answerHtml", "\"\""), Arguments.of("answerHtml", "\"<p></p>\""),
                Arguments.of("answerHtml", "\"<p><img src='x'></p>\""),
                Arguments.of("answerHtml", "\"<script>제거할 글</script>\""), Arguments.of("answerHtml", "\"<p>&#x202F;</p>\""));
    }

    @Test
    @WithLoginAdmin(id = 9002)
    @DisplayName("분류 변경 시 맨 뒤로 옮기고 숨기면 고객에게서만 사라진다")
    void movesChangedCategoryAndHides() throws Exception {
        String changed = mapper.readTree(updateBody(OLD_TIME)).asObject().put("category", "결제").put("visible", false).toString();
        update(101L, changed).andExpect(status().isOk()).andExpect(jsonPath("$.data.visible").value(false));
        entityManager.flush();
        assertThat(jdbc.queryForMap("select display_order, created_by, updated_by from faq where id = 101"))
                .containsEntry("display_order", 31).containsEntry("created_by", 9001L).containsEntry("updated_by", 9002L);
        mvc.perform(get(URL)).andExpect(jsonPath("$.data[*].id", contains(103, 102, 101)));
        mvc.perform(get("/api/faqs")).andExpect(jsonPath("$.data[*].id", contains(103)));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("같은 초에도 저장할 때마다 수정 시각이 늘고 옛 값은 모두 충돌한다")
    void advancesVersionOnEverySave() throws Exception {
        var versions = new ArrayList<String>();
        versions.add(OLD_TIME);
        for (int i = 0; i < 3; i++) {
            String current = versions.getLast();
            String response = update(101L, updateBody(current)).andExpect(status().isOk()).andReturn()
                    .getResponse().getContentAsString();
            String next = mapper.readTree(response).path("data").path("updatedAt").stringValue();
            assertThat(OffsetDateTime.parse(next).toInstant()).isEqualTo(OffsetDateTime.parse(current).toInstant().plusSeconds(1));
            versions.add(next);
        }
        for (String old : versions.subList(0, 3)) {
            update(101L, updateBody(old)).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("FAQ_CHANGED"));
        }
        entityManager.flush();
        assertThat(jdbc.queryForObject("select display_order from faq where id = 101", Integer.class)).isEqualTo(5);
        mvc.perform(get(URL)).andExpect(jsonPath("$.data[0].updatedAt").value(versions.getLast()));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("없는 번호는 404지만 번호나 수정 시각이 잘못되면 먼저 400을 반환한다")
    void validatesUpdateBeforeLookup() throws Exception {
        update(999L, updateBody(OLD_TIME)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("FAQ_NOT_FOUND"));
        update(999L, updateBody("2026-12-14T10:00:00")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value("updatedAt"));
        update(0L, updateBody(OLD_TIME)).andExpect(status().isBadRequest());
    }

    private String updateBody(String version) {
        return mapper.readTree(BODY).asObject().put("updatedAt", version).toString();
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(withCsrf(mvc, post(URL).contentType(APPLICATION_JSON).content(body)));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mvc.perform(withCsrf(mvc, put(URL + "/{id}", id).contentType(APPLICATION_JSON).content(body)));
    }
}
