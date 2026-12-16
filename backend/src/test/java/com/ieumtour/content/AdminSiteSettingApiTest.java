package com.ieumtour.content;

import static com.ieumtour.support.AdminLogin.withCsrf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ieumtour.content.service.SiteSettingService;
import com.ieumtour.support.TestcontainersConfig;
import com.ieumtour.support.WithLoginAdmin;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
@Transactional
@Sql({"/member/fixtures.sql", "/content/fixtures.sql"})
class AdminSiteSettingApiTest {
    private static final String URL = "/api/admin/site-settings";
    private static final String BODY = """
            {
              "companyName":"이음여행(예시)", "ceoName":"홍길동", "businessNo":"123-45-67890",
              "tourismBusinessNo":"제2026-000001호", "mailOrderBusinessNo":null,
              "address":"(예시 주소)", "guaranteeInsurance":"(예시 보증보험 안내)",
              "logoUrl":"https://example.com/logo", "phone":"031-000-0000", "email":"help@example.com",
              "businessHours":"평일 09:00–18:00", "lunchHours":"12:00~13:00", "kakaoChannelUrl":null,
              "bankAccount":{"bankName":"예시은행","accountNo":"000-0000-0000-00","accountHolder":"이음여행(예시)"},
              "relatedLinks":[{"name":"하","url":"https://example.com/b"},{"name":"가","url":"http://example.com/a"}],
              "snsLinks":[{"type":"YOUTUBE","url":"https://example.com/y"},{"type":"BLOG","url":"https://example.com/b"}],
              "unpaidReleaseDays":0, "domesticFullPaymentLimitAmount":500000, "version":0
            }
            """;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired JsonMapper mapper;
    @Autowired SiteSettingService settings;

    @Test
    @DisplayName("관리자 조회와 저장은 미로그인 401, 일반 사용자 403이다")
    void requiresAdmin() throws Exception {
        mvc.perform(get(URL)).andExpect(status().isUnauthorized());
        save(BODY).andExpect(status().isUnauthorized());
        mvc.perform(get(URL).with(user("고객").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(withCsrf(mvc, put(URL).contentType(APPLICATION_JSON).content(BODY))
                .with(user("고객").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("관리자도 CSRF 토큰이 없으면 저장할 수 없다")
    void requiresToken() throws Exception {
        mvc.perform(put(URL).contentType(APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
    }

    @Test
    @WithLoginAdmin
    @DisplayName("서버 내부와 관리자 조회가 미설정 2일과 저장한 0일·5일을 같은 값으로 읽는다")
    void readsUnpaidReleaseDays() throws Exception {
        jdbc.update("delete from site_setting where setting_key = 'unpaid_release_days'");
        mvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.data.unpaidReleaseDays").value(2));
        assertThat(settings.getUnpaidReleaseDays()).isEqualTo(2);

        save(BODY).andExpect(status().isOk()).andExpect(jsonPath("$.data.unpaidReleaseDays").value(0));
        assertThat(settings.getUnpaidReleaseDays()).isZero();

        var next = mapper.readTree(BODY).asObject().put("version", 1).put("unpaidReleaseDays", 5);
        save(next.toString()).andExpect(status().isOk()).andExpect(jsonPath("$.data.unpaidReleaseDays").value(5));
        assertThat(settings.getUnpaidReleaseDays()).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"기간", "2.5", "-1", "31", "2147483648", " \t "})
    @WithLoginAdmin
    @DisplayName("저장된 해제 기간이 잘못되면 서버 내부와 관리자 조회가 기본 2일을 반환한다")
    void usesDefaultForInvalidUnpaidReleaseDays(String stored) throws Exception {
        jdbc.update("update site_setting set setting_value = ? where setting_key = 'unpaid_release_days'", stored);

        assertThat(settings.getUnpaidReleaseDays()).isEqualTo(2);
        mvc.perform(get(URL)).andExpect(status().isOk()).andExpect(jsonPath("$.data.unpaidReleaseDays").value(2));
    }

    @Test
    @WithLoginAdmin
    @DisplayName("상한 금액과 계좌 저장 뒤 이전 버전은 거절하고 공개 설정만 순서 그대로 고객에게 보낸다")
    void saveAndRead() throws Exception {
        jdbc.update("update site_setting set updated_by = 9002, updated_at = '2020-01-01' where setting_key in ('company_name','bank_account_no')");
        String first = BODY.replace("500000", "9007199254740991");
        var expected = mapper.readTree(first).asObject().put("infantOccupiesSeat", true).put("version", 1);
        assertThat(data(save(first))).isEqualTo(expected);
        assertThat(jdbc.queryForObject("""
                select exists(select 1 from pg_locks where pid = pg_backend_pid() and relation = 'site_setting'::regclass
                and mode = 'ShareRowExclusiveLock' and granted)
                """, Boolean.class)).isTrue();
        save(first.replace("예시은행", "시험 은행").replace("09:00", "10:00")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("SITE_SETTINGS_CHANGED"));
        assertThat(data(mvc.perform(get(URL)))).isEqualTo(expected);
        assertThat(settings.getDomesticFullPaymentLimitAmount()).hasValue(9_007_199_254_740_991L);
        expected.remove(List.of("version", "unpaidReleaseDays", "infantOccupiesSeat", "domesticFullPaymentLimitAmount"));
        expected.putNull("cityTourUrl").putNull("companyIntroHtml");
        expected.put("lodgingMenuEnabled", false).put("passMenuEnabled", false);
        assertThat(data(mvc.perform(get("/api/site-settings")))).isEqualTo(expected);
        assertThat(jdbc.queryForObject("""
                select count(*) from site_setting where setting_key in ('company_name', 'lunch_hours')
                and updated_by = 9001 and updated_at > '2020-01-02'
                """, Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("""
                select updated_by from site_setting where setting_key = 'bank_account_no' and updated_at = '2020-01-01'
                """, Long.class)).isEqualTo(9002L);
    }

    @Test
    @WithLoginAdmin
    @DisplayName("해제 기간 30일을 저장하고 0원과 미설정을 구분하며 계좌와 점심시간을 해제한다")
    void clearFields() throws Exception {
        var body = mapper.readTree(BODY).asObject().put("unpaidReleaseDays", 30);
        body.put("domesticFullPaymentLimitAmount", 0).put("logoUrl", "https://이음여행.한국:65535/로고");
        body.set("version", data(save(body.toString())).get("version"));
        assertThat(settings.getUnpaidReleaseDays()).isEqualTo(30);
        assertThat(settings.getDomesticFullPaymentLimitAmount()).hasValue(0);
        body.putNull("domesticFullPaymentLimitAmount").putNull("lunchHours").putNull("bankAccount");
        assertThat(data(save(body.toString()))).isEqualTo(body.put("version", 2).put("infantOccupiesSeat", true));
        assertThat(settings.getDomesticFullPaymentLimitAmount()).isEmpty();
    }

    @Test
    @WithLoginAdmin
    @DisplayName("선택 칸 누락과 잘못된 값은 해당 칸을 알려 주고 설정 전체를 그대로 둔다")
    void invalidFields() throws Exception {
        var before = data(mvc.perform(get(URL)));
        invalid(BODY.replace("\"email\":\"help@example.com\",", ""), "email");
        invalid(BODY.replace("이음여행(예시)", "  "), "companyName");
        invalid(BODY.replace("예시은행", ""), "bankAccount.bankName");
        invalid(BODY.replace("12:00", "24:60"), "lunchHours");
        for (String logo : List.of("javascript:void(0)", "https://example.com:-1/logo", "https://example.com:65536")) {
            invalid(BODY.replace("https://example.com/logo", logo), "logoUrl");
        }
        invalid(BODY.replace("https://example.com/y", "http:/missing"), "snsLinks[0].url");
        invalid(BODY.replaceFirst("https://example[.]com/b", "https://user@example.com/b"), "relatedLinks[0].url");
        invalid(BODY.replace("BLOG", "UNKNOWN"), "snsLinks[1].type");
        invalid(BODY.replace("\"unpaidReleaseDays\":0", "\"unpaidReleaseDays\":31"), "unpaidReleaseDays");
        for (String field : new String[]{"infantOccupiesSeat", "companyIntroHtml", "cityTourUrl"}) {
            invalid(BODY.replaceFirst("\\{", "{\"" + field + "\":null,"), field);
        }
        invalid(BODY.replace(", \"version\":0", ""), "version");
        for (String amount : new String[]{"-1", "1.0", "\"100\"", "9007199254740992", "9223372036854775808"}) {
            invalid(BODY.replace("500000", amount), "domesticFullPaymentLimitAmount");
        }
        assertThat(data(mvc.perform(get(URL)))).isEqualTo(before);
    }

    /** 잘못된 칸의 이름까지 확인한다. */
    private void invalid(String body, String field) throws Exception {
        save(body).andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.error.fieldErrors[0].field").value(field));
    }

    /** 화면과 같이 CSRF 머리글과 전체 설정을 보낸다. */
    private ResultActions save(String body) throws Exception {
        return mvc.perform(withCsrf(mvc, put(URL).contentType(APPLICATION_JSON).content(body)));
    }

    /** 값이 빈 칸과 비공개 칸까지 비교하도록 성공 응답 전체를 읽는다. */
    private JsonNode data(ResultActions result) throws Exception {
        return mapper.readTree(result.andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray()).get("data");
    }
}
