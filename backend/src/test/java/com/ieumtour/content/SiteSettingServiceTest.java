package com.ieumtour.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ieumtour.content.repository.SiteSettingRepository;
import com.ieumtour.content.service.SiteSettingService;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class SiteSettingServiceTest {

    private static final String PAYMENT_LIMIT_KEY = "domestic_full_payment_limit_amount";

    private final SiteSettingRepository repository = mock(SiteSettingRepository.class);
    private final SiteSettingService service = new SiteSettingService(repository, JsonMapper.builder().build());

    @ParameterizedTest
    @ValueSource(longs = {0L, 500_000L, Long.MAX_VALUE})
    @DisplayName("사이트 설정에 저장된 원 단위 금액을 읽는다")
    void readsConfiguredAmount(long value) {
        when(repository.findValueBySettingKey(PAYMENT_LIMIT_KEY)).thenReturn(Optional.of(Long.toString(value)));

        assertThat(service.getDomesticFullPaymentLimitAmount()).hasValue(value);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" \t "})
    @DisplayName("키가 없거나 값이 비어 있으면 미설정으로 읽는다")
    void readsBlankOrMissingAmountAsUnset(String value) {
        when(repository.findValueBySettingKey(PAYMENT_LIMIT_KEY)).thenReturn(Optional.ofNullable(value));

        assertThat(service.getDomesticFullPaymentLimitAmount()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "500000.5", "금액", "9223372036854775808"})
    @DisplayName("잘못된 금액은 미설정이 아닌 설정 오류로 처리한다")
    void rejectsInvalidStoredAmount(String value) {
        when(repository.findValueBySettingKey(PAYMENT_LIMIT_KEY)).thenReturn(Optional.of(value));

        assertThatThrownBy(service::getDomesticFullPaymentLimitAmount)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(PAYMENT_LIMIT_KEY);
    }
}
