package com.ieumtour.content.service;

import com.ieumtour.content.dto.SiteSettings;
import com.ieumtour.content.dto.SiteSettings.BankAccount;
import com.ieumtour.content.dto.SiteSettings.RelatedLink;
import com.ieumtour.content.dto.SiteSettings.SnsLink;
import com.ieumtour.content.repository.SiteSettingRepository;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SiteSettingService {

    static final String DOMESTIC_FULL_PAYMENT_LIMIT_AMOUNT = "domestic_full_payment_limit_amount";
    static final String UNPAID_RELEASE_DAYS = "unpaid_release_days";
    static final List<String> PUBLIC_KEYS =
            Arrays.stream(PublicKey.values()).map(PublicKey::settingKey).toList();

    private static final int DEFAULT_UNPAID_RELEASE_DAYS = 2;

    private final SiteSettingRepository siteSettingRepository;
    private final JsonMapper jsonMapper;

    /** 공개 설정만 읽어 고객 응답으로 묶는다. */
    public SiteSettings getPublicSettings() {
        SiteSettings settings = publicFields(readValues(PUBLIC_KEYS));
        if (settings.companyName() == null) {
            throw new IllegalStateException("필수 사이트 설정 company_name이 비어 있습니다.");
        }
        return settings;
    }

    /** 요청한 키를 한 번에 읽고 빈 문자열은 미설정으로 취급한다. */
    Map<String, String> readValues(List<String> keys) {
        Map<String, String> values = new HashMap<>();
        siteSettingRepository.findBySettingKeyIn(keys).forEach(setting -> {
            if (StringUtils.hasText(setting.getSettingValue())) {
                values.put(setting.getSettingKey(), setting.getSettingValue());
            }
        });
        return values;
    }

    /** 관리자도 같은 방식으로 계좌와 링크를 읽는다. */
    SiteSettings publicFields(Map<String, String> values) {
        return new SiteSettings(
                values.get(PublicKey.COMPANY_NAME.settingKey()),
                values.get(PublicKey.CEO_NAME.settingKey()),
                values.get(PublicKey.BUSINESS_NO.settingKey()),
                values.get(PublicKey.TOURISM_BUSINESS_NO.settingKey()),
                values.get(PublicKey.MAIL_ORDER_BUSINESS_NO.settingKey()),
                values.get(PublicKey.GUARANTEE_INSURANCE.settingKey()),
                values.get(PublicKey.ADDRESS.settingKey()),
                values.get(PublicKey.PHONE.settingKey()),
                values.get(PublicKey.EMAIL.settingKey()),
                values.get(PublicKey.BUSINESS_HOURS.settingKey()),
                values.get(PublicKey.LUNCH_HOURS.settingKey()),
                values.get(PublicKey.LOGO_URL.settingKey()),
                bankAccount(values),
                values.get(PublicKey.KAKAO_CHANNEL_URL.settingKey()),
                values.get(PublicKey.COMPANY_INTRO_HTML.settingKey()),
                values.get(PublicKey.CITY_TOUR_URL.settingKey()),
                "Y".equals(values.get(PublicKey.LODGING_MENU_ENABLED.settingKey())),
                "Y".equals(values.get(PublicKey.PASS_MENU_ENABLED.settingKey())),
                readLinks(values, PublicKey.RELATED_LINKS, RelatedLink[].class),
                readLinks(values, PublicKey.SNS_LINKS, SnsLink[].class));
    }

    /** 국내 예약 검증에 쓸 전액 결제 기준 금액을 읽는다. */
    public OptionalLong getDomesticFullPaymentLimitAmount() {
        String stored = siteSettingRepository.findValueBySettingKey(DOMESTIC_FULL_PAYMENT_LIMIT_AMOUNT).orElse(null);
        return paymentLimit(stored);
    }

    /** 예약 기한 계산에 쓸 운영 설정을 읽는다. 미설정이거나 잘못된 값이면 2일을 반환한다. */
    public int getUnpaidReleaseDays() {
        return unpaidReleaseDays(siteSettingRepository.findValueBySettingKey(UNPAID_RELEASE_DAYS).orElse(null));
    }

    /** 관리자 조회와 예약에 0~30일 범위의 같은 설정값을 적용한다. */
    static int unpaidReleaseDays(String stored) {
        if (!StringUtils.hasText(stored)) {
            return DEFAULT_UNPAID_RELEASE_DAYS;
        }

        try {
            int days = Integer.parseInt(stored.strip());
            return days >= 0 && days <= 30 ? days : DEFAULT_UNPAID_RELEASE_DAYS;
        } catch (NumberFormatException e) {
            return DEFAULT_UNPAID_RELEASE_DAYS;
        }
    }

    /** 미설정과 0원을 구분해 관리자와 예약에 같은 기준을 적용한다. */
    static OptionalLong paymentLimit(String stored) {
        if (!StringUtils.hasText(stored)) {
            return OptionalLong.empty();
        }

        String invalidAmountMessage = DOMESTIC_FULL_PAYMENT_LIMIT_AMOUNT + " 설정값은 0 이상의 원 단위 정수여야 합니다.";
        long amount;
        try {
            amount = Long.parseLong(stored.strip());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(invalidAmountMessage, e);
        }
        if (amount < 0) {
            throw new IllegalStateException(invalidAmountMessage);
        }
        return OptionalLong.of(amount);
    }

    /** 은행명·계좌번호·예금주가 모두 설정된 계좌만 공개한다. */
    private BankAccount bankAccount(Map<String, String> values) {
        String bankName = values.get(PublicKey.BANK_NAME.settingKey());
        String accountNo = values.get(PublicKey.BANK_ACCOUNT_NO.settingKey());
        String accountHolder = values.get(PublicKey.BANK_ACCOUNT_HOLDER.settingKey());
        return bankName == null || accountNo == null || accountHolder == null
                ? null : new BankAccount(bankName, accountNo, accountHolder);
    }

    /** 저장한 링크 목록의 순서를 유지하고 비어 있는 설정은 빈 목록으로 반환한다. */
    private <T> List<T> readLinks(Map<String, String> values, PublicKey key, Class<T[]> arrayType) {
        String json = values.get(key.settingKey());
        if (json == null) {
            return List.of();
        }
        try {
            T[] links = jsonMapper.readValue(json, arrayType);
            return links == null ? List.of() : List.of(links);
        } catch (JacksonException e) {
            throw new IllegalStateException("사이트 설정 " + key.settingKey() + "의 목록을 읽을 수 없습니다.", e);
        }
    }

    /** ERD 5.7에서 고객 공개로 지정된 설정 키. */
    private enum PublicKey {
        COMPANY_NAME,
        CEO_NAME,
        BUSINESS_NO,
        TOURISM_BUSINESS_NO,
        MAIL_ORDER_BUSINESS_NO,
        GUARANTEE_INSURANCE,
        ADDRESS,
        PHONE,
        EMAIL,
        BUSINESS_HOURS,
        LUNCH_HOURS,
        LOGO_URL,
        BANK_NAME,
        BANK_ACCOUNT_NO,
        BANK_ACCOUNT_HOLDER,
        KAKAO_CHANNEL_URL,
        COMPANY_INTRO_HTML,
        CITY_TOUR_URL,
        LODGING_MENU_ENABLED,
        PASS_MENU_ENABLED,
        RELATED_LINKS,
        SNS_LINKS;

        /** 열거 값 이름을 DB에 저장한 키로 바꾼다. */
        String settingKey() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
