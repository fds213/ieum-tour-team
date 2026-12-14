package com.ieumtour.content;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
class FaqApiTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("비회원에게 공개 질문만 표시 순서와 번호 순으로 내려준다")
    @Sql(statements = """
            insert into faq (category, question, answer_html, display_order, visible) values
            ('예약', '나중 질문', '<p>나중</p>', 20, true),
            ('예약', '숨긴 질문', '<p>비공개</p>', 1, false),
            ('환불', '먼저 등록', '<p>첫 답</p>', 10, true),
            ('예약', '다음 등록', '<p>둘째 답</p>', 10, true);
            """)
    void listsPublicFaqsInDisplayOrder() throws Exception {
        mockMvc.perform(get("/api/faqs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[*].question", contains("먼저 등록", "다음 등록", "나중 질문")))
                .andExpect(jsonPath("$.data[0].category").value("환불"))
                .andExpect(jsonPath("$.data[0].answerHtml").value("<p>첫 답</p>"))
                .andExpect(jsonPath("$.data[0].id").isNumber());
    }

    @Test
    @DisplayName("숨긴 질문만 등록되어 있으면 빈 목록을 반환한다")
    @Sql(statements = """
            insert into faq (category, question, answer_html, display_order, visible)
            values ('예약', '숨긴 질문', '<p>비공개</p>', 1, false);
            """)
    void returnsEmptyWhenAllFaqsAreHidden() throws Exception {
        mockMvc.perform(get("/api/faqs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", empty()));
    }
}
