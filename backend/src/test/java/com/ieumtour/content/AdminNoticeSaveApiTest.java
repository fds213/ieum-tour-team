package com.ieumtour.content;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.persistence.EntityManager;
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
@Import(TestcontainersConfig.class)
@Transactional
@Sql({"/member/fixtures.sql", "/content/notices.sql"})
class AdminNoticeSaveApiTest {

    private static final String URL = "/api/admin/notices";
    private static final String BODY = """
            {"title":"  시험 공지  ","contentHtml":"<p><strong>안내</strong></p><script>제거할 글</script>",
             "pinned":false,"visible":false}
            """;

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;
    @Autowired private JsonMapper mapper;

    @Test
    @DisplayName("공지 등록·수정은 미로그인 401, 일반 사용자 403이다")
    void requiresAdmin() throws Exception {
        create(BODY).andExpect(status().isUnauthorized());
        update(102, BODY).andExpect(status().isUnauthorized());

        mvc.perform(withCsrf(mvc, post(URL).contentType(APPLICATION_JSON).content(BODY))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, put(URL + "/{id}", 102).contentType(APPLICATION_JSON).content(BODY))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("관리자도 CSRF 토큰이 없으면 등록·수정할 수 없다")
    void requiresCsrf() throws Exception {
        mvc.perform(post(URL).contentType(APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
        mvc.perform(put(URL + "/{id}", 102).contentType(APPLICATION_JSON).content(BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("등록할 때 제목을 다듬고 본문을 정리해 숨김 공지와 등록 정보를 저장한다")
    void createsHiddenNotice() throws Exception {
        var result = create(BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("시험 공지"))
                .andExpect(jsonPath("$.data.contentHtml").value("<p><strong>안내</strong></p>"))
                .andExpect(jsonPath("$.data.pinned").value(false))
                .andExpect(jsonPath("$.data.visible").value(false))
                .andExpect(jsonPath("$.data.createdAt").isString())
                .andReturn();
        long id = mapper.readTree(result.getResponse().getContentAsString()).path("data").path("id").asLong();
        entityManager.flush();

        assertThat(jdbc.queryForMap("select created_by, updated_by, content_html from notice where id = ?", id))
                .containsEntry("created_by", 9001L)
                .containsEntry("updated_by", 9001L)
                .containsEntry("content_html", "<p><strong>안내</strong></p>");
        mvc.perform(get(URL + "/{id}", id)).andExpect(status().isOk());
        mvc.perform(get("/api/notices/{id}", id)).andExpect(status().isNotFound());
    }

    @Test
    @WithLoginAdmin(id = 9002)
    @DisplayName("공개 공지를 숨기면 고객 조회·메인에서 빠지고 처음 등록한 정보는 남는다")
    void hidesNoticeAndPreservesCreator() throws Exception {
        jdbc.update("update notice set created_by = 9001, updated_at = '2026-11-22 10:00:00+09' where id = 102");
        mvc.perform(get("/api/main")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notices[*].id", hasItem(102)));

        update(102, BODY).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(102))
                .andExpect(jsonPath("$.data.title").value("시험 공지"))
                .andExpect(jsonPath("$.data.contentHtml").value("<p><strong>안내</strong></p>"))
                .andExpect(jsonPath("$.data.pinned").value(false))
                .andExpect(jsonPath("$.data.visible").value(false))
                .andExpect(jsonPath("$.data.createdAt").value("2026-11-22T10:00:00+09:00"));
        entityManager.flush();

        assertThat(jdbc.queryForMap("""
                select created_by, updated_by, updated_at > created_at as modified from notice where id = 102
                """)).containsEntry("created_by", 9001L)
                .containsEntry("updated_by", 9002L)
                .containsEntry("modified", true);
        mvc.perform(get(URL + "/{id}", 102)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.visible").value(false));
        mvc.perform(get("/api/notices/{id}", 102)).andExpect(status().isNotFound());
        mvc.perform(get("/api/notices")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[*].id", not(hasItem(102))));
        mvc.perform(get("/api/main")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notices[*].id", not(hasItem(102))));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("없는 공지를 수정하면 404를 반환한다")
    void rejectsMissingNotice() throws Exception {
        update(999, BODY).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("NOTICE_NOT_FOUND"));
    }

    @ParameterizedTest
    @MethodSource("invalidInputs")
    @WithLoginAdmin
    @DisplayName("잘못된 저장 입력은 400과 입력칸 오류를 반환한다")
    void rejectsInvalidFields(String field, String jsonValue) throws Exception {
        var body = mapper.readTree(BODY).asObject();
        if (jsonValue == null) {
            body.remove(field);
        } else {
            body.set(field, mapper.readTree(jsonValue));
        }

        invalidField(create(body.toString()), field);
        invalidField(update(102, body.toString()), field);
    }

    static Stream<Arguments> invalidInputs() {
        return Stream.of(
                Arguments.of("title", "\"   \""),
                Arguments.of("title", "\"" + "가".repeat(201) + "\""),
                Arguments.of("title", "10"),
                Arguments.of("contentHtml", "\"<p>&nbsp;<br></p>\""),
                Arguments.of("contentHtml", "\"<script>제거할 글</script>\""),
                Arguments.of("contentHtml", "null"),
                Arguments.of("pinned", null),
                Arguments.of("pinned", "\"false\""),
                Arguments.of("visible", "null"),
                Arguments.of("visible", "1"));
    }

    private ResultActions create(String body) throws Exception {
        return mvc.perform(withCsrf(mvc, post(URL).contentType(APPLICATION_JSON).content(body)));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mvc.perform(withCsrf(mvc, put(URL + "/{id}", id).contentType(APPLICATION_JSON).content(body)));
    }

    private void invalidField(ResultActions result, String field) throws Exception {
        result.andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
    }
}
