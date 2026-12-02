package com.ieumtour.common.config;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalTime;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * JSON 모양 중 Spring Boot 기본값과 다른 것. 규칙: docs/api/README.md 3.4.
 *
 * <ul>
 *   <li>시각만 있는 값({@link LocalTime}): 기본은 {@code "09:30:00"}이지만 API는 {@code "09:30"}이다. 받을 때도 같은 모양이다.
 * </ul>
 *
 * <p>나머지는 기본값이 규칙과 같다(ProductApiTest가 응답 글자로 확인한다): 날짜 {@code "2026-12-24"}, 달 {@code "2026-12"},
 * 날짜+시각은 값에 붙은 시간대 그대로({@code KoreaTime.toApi}로 {@code +09:00}을 붙여 넣는다).
 */
@Configuration
public class JacksonConfig {

    /** 시각만 있는 값을 {@code HH:mm} 모양으로 주고받는다. */
    @Bean
    JsonMapperBuilderCustomizer timeOnlyFormat() {
        return builder -> builder.withConfigOverride(
                LocalTime.class, override -> override.setFormat(JsonFormat.Value.forPattern("HH:mm")));
    }
}
