package com.ieumtour.content;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.FixedClockConfig;
import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfig.class, FixedClockConfig.class})
@Transactional
class TermApiTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Test
    @Sql("/content/fixtures.sql")
    @DisplayName("시행 중인 최신 약관을 종류별로 한 판씩, 명세의 순서와 동의·표시 정보로 반환한다")
    void listsCurrentTerms() throws Exception {
        mockMvc.perform(get("/api/terms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[*].termsType", contains(
                        "SERVICE", "OVERSEAS_TRAVEL", "DOMESTIC_TRAVEL", "DISPUTE_RESOLUTION",
                        "PRIVACY_POLICY", "PRIVACY_CONSENT", "MARKETING")))
                .andExpect(jsonPath("$.data[0].id", greaterThan(0)))
                .andExpect(jsonPath("$.data[0].title").value("이용약관"))
                .andExpect(jsonPath("$.data[0].version").value("시험 현재 판"))
                .andExpect(jsonPath("$.data[0].effectiveAt").value("2026-12-01T12:00:00+09:00"))
                .andExpect(jsonPath("$.data[0].contentHtml").value("<p>(예시 글) 현재 판</p>"))
                .andExpect(jsonPath("$.data[*].required", contains(true, true, true, false, false, true, false)))
                .andExpect(jsonPath("$.data[*].agreeAtBooking", contains(true, true, true, false, false, true, true)))
                .andExpect(jsonPath("$.data[*].appliesTo", contains(
                        "ALL", "OVERSEAS", "DOMESTIC", "ALL", "ALL", "ALL", "ALL")))
                .andExpect(jsonPath("$.data[*].listed", contains(true, true, true, true, true, false, false)));
    }

    @Test
    @Sql("/content/fixtures.sql")
    @DisplayName("가입용과 예약용 개인정보 동의의 최신 판을 따로 읽고 가입용은 예약·목록에 표시하지 않는다")
    void listsSignupPrivacyConsentSeparately() throws Exception {
        // 별도 DB 작업이 반영되기 전에도 조회를 시험할 수 있게 이 트랜잭션에서만 종류 제약을 해제한다.
        jdbcTemplate.execute("alter table terms drop constraint if exists terms_type_valid");
        jdbcTemplate.update("""
                insert into terms (terms_type, title, version, content_html, effective_at)
                values
                    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 이전 판',
                     '<p>이전 동의</p>', '2026-11-01 00:00:00+09'),
                    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 첫 시행 판',
                     '<p>첫 동의</p>', '2026-12-01 12:00:00+09'),
                    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 같은 시각의 최신 판',
                     '<p>가입에 사용하는 동의</p>', '2026-12-01 12:00:00+09'),
                    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 미래 판',
                     '<p>미래 동의</p>', '2026-12-02 00:00:00+09')
                """);

        mockMvc.perform(get("/api/terms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(8))
                .andExpect(jsonPath("$.data[5].termsType").value("PRIVACY_CONSENT"))
                .andExpect(jsonPath("$.data[5].version").value("시험 현재 판"))
                .andExpect(jsonPath("$.data[5].required").value(true))
                .andExpect(jsonPath("$.data[5].agreeAtBooking").value(true))
                .andExpect(jsonPath("$.data[7].termsType").value("SIGNUP_PRIVACY_CONSENT"))
                .andExpect(jsonPath("$.data[7].version").value("시험 같은 시각의 최신 판"))
                .andExpect(jsonPath("$.data[7].contentHtml").value("<p>가입에 사용하는 동의</p>"))
                .andExpect(jsonPath("$.data[7].required").value(false))
                .andExpect(jsonPath("$.data[7].agreeAtBooking").value(false))
                .andExpect(jsonPath("$.data[7].listed").value(false));
    }

    @Test
    @Sql("/content/fixtures.sql")
    @DisplayName("같은 종류에서 시행 시각이 같으면 ID가 큰 판을 반환한다")
    void usesLargerIdWhenEffectiveTimesMatch() throws Exception {
        jdbcTemplate.update("""
                insert into terms (terms_type, title, version, content_html, effective_at)
                select terms_type, title, '시험 동시 시행 판', content_html, effective_at from terms
                where terms_type = 'SERVICE' and version = '시험 현재 판'
                """);

        mockMvc.perform(get("/api/terms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(7))
                .andExpect(jsonPath("$.data[0].version").value("시험 동시 시행 판"));
    }

    @Test
    @DisplayName("미래 판만 있으면 빈 배열을 반환한다")
    void returnsEmptyWhenNoTermsAreEffective() throws Exception {
        jdbcTemplate.update("""
                insert into terms (terms_type, title, version, content_html, effective_at)
                values ('SERVICE', '이용약관', '시험 미래 판', '<p>(예시 글) 미래 판</p>', '2026-12-02 00:00:00+09')
                """);

        mockMvc.perform(get("/api/terms"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data", empty()));
    }
}
