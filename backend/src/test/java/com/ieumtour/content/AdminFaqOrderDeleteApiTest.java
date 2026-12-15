package com.ieumtour.content;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import jakarta.persistence.EntityManager;
import java.net.URI;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Transactional
@Sql(scripts = "/member/fixtures.sql", statements = """
        insert into faq (id, category, question, answer_html, display_order, visible, updated_at, updated_by) values
        (201, '예약', '첫 질문', '<p>첫 답</p>', 10, true, '2026-12-14 10:00:00.123+09', 9001),
        (202, '결제', '숨긴 질문', '<p>숨긴 답</p>', 20, false, '2026-12-14 10:00:00+09', 9002),
        (203, '예약', '다음 질문', '<p>둘째 답</p>', 30, true, '2026-12-14 10:00:00+09', 9001),
        (204, '기타', '끝 질문', '<p>끝 답</p>', 40, true, '2026-12-14 10:00:00+09', 9002);
        """)
class AdminFaqOrderDeleteApiTest {

    private static final String URL = "/api/admin/faqs";
    private static final String VERSION = "2026-12-14T10:00:00+09:00";
    private static final String BEFORE = """
            [{"id":201,"category":"예약"},{"id":202,"category":"결제"},
             {"id":203,"category":"예약"},{"id":204,"category":"기타"}]
            """;
    private static final String REORDER = order("[203,202,201,204]", BEFORE);

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManager entityManager;

    @Test
    @DisplayName("순서 변경과 삭제는 미로그인 401, 일반 사용자 403이다")
    void requiresAdmin() throws Exception {
        reorder(REORDER).andExpect(status().isUnauthorized());
        remove("201", VERSION).andExpect(status().isUnauthorized());
        mvc.perform(withCsrf(mvc, patch(URL + "/order").contentType(APPLICATION_JSON).content(REORDER))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, delete(URL + "/201").param("updatedAt", VERSION))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("관리자라도 CSRF 토큰 없이 순서를 바꾸거나 삭제할 수 없다")
    void requiresCsrf() throws Exception {
        mvc.perform(patch(URL + "/order").contentType(APPLICATION_JSON).content(REORDER)).andExpect(status().isForbidden());
        mvc.perform(delete(URL + "/201").param("updatedAt", VERSION)).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin(id = 9002)
    @DisplayName("전체 순서를 1부터 매기고 수정자와 수정 시각을 보존한다")
    void reordersWithoutChangingEditHistory() throws Exception {
        String audit = "select id, updated_at, updated_by from faq order by id";
        var before = jdbc.queryForList(audit);

        reorder(REORDER).andExpect(status().isOk()).andExpect(jsonPath("$.data[*].id", contains(203, 202, 201, 204)));
        entityManager.flush();

        assertThat(jdbc.queryForList(audit)).isEqualTo(before);
        assertThat(jdbc.queryForList("select display_order from faq order by id", Integer.class))
                .containsExactly(3, 2, 1, 4);
        mvc.perform(get(URL)).andExpect(jsonPath("$.data[*].id", contains(203, 202, 201, 204)));
        mvc.perform(get("/api/faqs")).andExpect(jsonPath("$.data[*].id", contains(203, 201, 204)));
    }

    @ParameterizedTest
    @MethodSource("invalidOrders")
    @WithLoginAdmin
    @DisplayName("순서 목록이 비었거나 번호·분류·두 목록의 대응이 잘못되면 400이다")
    void rejectsInvalidOrderBody(String body) throws Exception {
        reorder(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        assertThat(jdbc.queryForList("select display_order from faq order by id", Integer.class))
                .containsExactly(10, 20, 30, 40);
    }

    static Stream<Arguments> invalidOrders() {
        return Stream.of(
                Arguments.of("{}"),
                Arguments.of(order("[]", BEFORE)),
                Arguments.of(order("[203,202,201,204]", "[]")),
                Arguments.of(order("[203,202,201,201]", BEFORE)),
                Arguments.of(order("[203,202,201,204]", BEFORE.replace("204", "203"))),
                Arguments.of(order("[203,202,201,205]", BEFORE)),
                Arguments.of(order("[203,202,201,0]", BEFORE)),
                Arguments.of(order("[203,202,201,204.0]", BEFORE)),
                Arguments.of(order("[203,202,201,9223372036854775808]", BEFORE)),
                Arguments.of(order("[203,202,201,204]", BEFORE.replace("기타", "   "))));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "update faq set category = '다른 분류' where id = 204",
            "insert into faq (category, question, answer_html, display_order, visible) values ('기타', '새 FAQ', '<p>답</p>', 41, false)",
            "delete from faq where id = 202",
    })
    @WithLoginAdmin
    @DisplayName("그사이 분류만 바뀌거나 FAQ가 추가·삭제되면 이전 목록으로 정렬하지 않는다")
    void rejectsStaleSnapshot(String change) throws Exception {
        jdbc.update(change);
        String select = "select id, display_order, category from faq order by id";
        var before = jdbc.queryForList(select);

        reorder(REORDER).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("FAQ_CHANGED"));
        entityManager.flush();

        assertThat(jdbc.queryForList(select)).isEqualTo(before);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("먼저 저장한 새 순서를 옛 순서의 재요청이 되돌리지 못한다")
    void rejectsAnEarlierOrder() throws Exception {
        reorder(REORDER).andExpect(status().isOk());
        reorder(order("[201,202,204,203]", BEFORE)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("FAQ_CHANGED"));
        mvc.perform(get(URL)).andExpect(jsonPath("$.data[*].id", contains(203, 202, 201, 204)));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("유효한 수정 시각이면 질문을 지우고 다른 표시 순서는 유지한다")
    void deletesWithCurrentVersion() throws Exception {
        URI url = URI.create(URL + "/201?updatedAt=2026-12-14T10:00:00%2B09:00");
        mvc.perform(withCsrf(mvc, delete(url))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(nullValue()));
        entityManager.flush();

        mvc.perform(get(URL)).andExpect(jsonPath("$.data[*].id", contains(202, 203, 204)));
        mvc.perform(get("/api/faqs")).andExpect(jsonPath("$.data[*].id", contains(203, 204)));
        assertThat(jdbc.queryForList("select display_order from faq order by id", Integer.class)).containsExactly(20, 30, 40);
        remove("201", VERSION).andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("FAQ_NOT_FOUND"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("다른 저장 뒤 옛 수정 시각으로 지우면 409이고 질문은 그대로 남는다")
    void protectsAnEditedFaq() throws Exception {
        mvc.perform(withCsrf(mvc, put(URL + "/201").contentType(APPLICATION_JSON).content("""
                {"category":"예약","question":"고친 질문","answerHtml":"<p>답</p>","visible":true,
                 "updatedAt":"2026-12-14T10:00:00+09:00"}
                """))).andExpect(status().isOk());
        remove("201", VERSION).andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("FAQ_CHANGED"));
        mvc.perform(get(URL)).andExpect(jsonPath("$.data[0].question").value("고친 질문"));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("삭제 주소의 번호·시각이 잘못되면 대상 조회보다 먼저 400을 반환한다")
    void validatesDeleteBeforeLookingUpFaq() throws Exception {
        remove("0", VERSION).andExpect(status().isBadRequest());
        remove("abc", VERSION).andExpect(status().isBadRequest());
        mvc.perform(withCsrf(mvc, delete(URL + "/201"))).andExpect(status().isBadRequest());
        remove("999", "abc").andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"));
        assertThat(jdbc.queryForObject("select count(*) from faq", Long.class)).isEqualTo(4L);
    }

    private static String order(String ids, String before) {
        return "{\"faqIds\":" + ids + ",\"before\":" + before + "}";
    }

    private ResultActions reorder(String body) throws Exception {
        return mvc.perform(withCsrf(mvc, patch(URL + "/order").contentType(APPLICATION_JSON).content(body)));
    }

    private ResultActions remove(String id, String updatedAt) throws Exception {
        return mvc.perform(withCsrf(mvc, delete(URL + "/{id}", id).param("updatedAt", updatedAt)));
    }
}
