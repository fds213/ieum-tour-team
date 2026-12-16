package com.ieumtour.content;

import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.support.TestcontainersConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
@Sql("/content/fixtures.sql")
class SiteSettingApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("로그인 없이 공개 설정만 반환하고 링크 순서를 유지한다")
    void returnsOnlyPublicSettings() throws Exception {
        jdbc.update("""
                insert into site_setting (setting_key, setting_value) values
                    ('ceo_name', '홍길동'),
                    ('business_no', '123-45-67890'),
                    ('tourism_business_no', '제2026-000001호'),
                    ('guarantee_insurance', '(시험 보증보험 안내)'),
                    ('address', '(시험 주소)'),
                    ('phone', '031-000-0000'),
                    ('email', 'help@example.com'),
                    ('business_hours', '평일 09:00–18:00'),
                    ('logo_url', 'https://example.com/logo.png'),
                    ('kakao_channel_url', 'https://example.com/kakao'),
                    ('company_intro_html', '<p>시험 회사 소개</p>'),
                    ('city_tour_url', 'https://example.com/citytour'),
                    ('lodging_menu_enabled', 'Y'),
                    ('pass_menu_enabled', 'N'),
                    ('domestic_full_payment_limit_amount', '500000'),
                    ('min_pax_cancel_notice', 'test'),
                    ('unlisted_test_setting', '숨긴 설정')
                """);
        jdbc.update("""
                update site_setting
                set setting_value = '[{"name":"지역 관광","url":"https://example.com/tour"},
                                      {"name":"시티투어","url":"https://example.com/citytour"}]'
                where setting_key = 'related_links'
                """);
        jdbc.update("""
                update site_setting
                set setting_value = '[{"type":"YOUTUBE","url":"https://example.com/video"},
                                      {"type":"BLOG","url":"https://example.com/blog"}]'
                where setting_key = 'sns_links'
                """);

        mvc.perform(get("/api/site-settings"))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "success": true,
                          "error": null,
                          "data": {
                            "companyName": "시험 여행사",
                            "ceoName": "홍길동",
                            "businessNo": "123-45-67890",
                            "tourismBusinessNo": "제2026-000001호",
                            "mailOrderBusinessNo": null,
                            "guaranteeInsurance": "(시험 보증보험 안내)",
                            "address": "(시험 주소)",
                            "phone": "031-000-0000",
                            "email": "help@example.com",
                            "businessHours": "평일 09:00–18:00",
                            "lunchHours": null,
                            "logoUrl": "https://example.com/logo.png",
                            "bankAccount": {
                              "bankName": "시험 은행",
                              "accountNo": "000-0000-0000-00",
                              "accountHolder": "시험 여행사"
                            },
                            "kakaoChannelUrl": "https://example.com/kakao",
                            "companyIntroHtml": "<p>시험 회사 소개</p>",
                            "cityTourUrl": "https://example.com/citytour",
                            "lodgingMenuEnabled": true,
                            "passMenuEnabled": false,
                            "relatedLinks": [
                              {"name":"지역 관광","url":"https://example.com/tour"},
                              {"name":"시티투어","url":"https://example.com/citytour"}
                            ],
                            "snsLinks": [
                              {"type":"YOUTUBE","url":"https://example.com/video"},
                              {"type":"BLOG","url":"https://example.com/blog"}
                            ]
                          }
                        }
                        """, JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("비어 있는 선택 값과 불완전한 계좌는 null, 링크 목록은 빈 배열이다")
    void returnsEmptyOptionalSettings() throws Exception {
        jdbc.update("update site_setting set setting_value = '  ' where setting_key = 'bank_account_holder'");
        jdbc.update("delete from site_setting where setting_key = 'related_links'");

        mvc.perform(get("/api/site-settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.companyName").value("시험 여행사"))
                .andExpect(jsonPath("$.data.phone").value(nullValue()))
                .andExpect(jsonPath("$.data.mailOrderBusinessNo").value(nullValue()))
                .andExpect(jsonPath("$.data.bankAccount").value(nullValue()))
                .andExpect(jsonPath("$.data.relatedLinks").isEmpty())
                .andExpect(jsonPath("$.data.snsLinks").isEmpty());
    }

    @Test
    @DisplayName("필수 상호가 비어 있으면 공통 서버 오류를 반환한다")
    void returnsErrorWhenCompanyNameIsMissing() throws Exception {
        jdbc.update("delete from site_setting where setting_key = 'company_name'");

        mvc.perform(get("/api/site-settings"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
    }
}
