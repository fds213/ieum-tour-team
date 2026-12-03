package com.ieumtour.support;

import com.ieumtour.common.util.KoreaTime;
import java.time.Clock;
import java.time.Instant;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 서버 시계를 2026-12-01 12:00(한국 시간)으로 고정한다. "오늘"과 마감 시각에 따라 답이 바뀌는 API를 시험할 때
 * {@code @Import}한다. 서버의 시계({@code ClockConfig}) 대신 이 시계가 쓰인다({@code @Primary}).
 */
@TestConfiguration(proxyBeanMethods = false)
public class FixedClockConfig {

    public static final Instant NOW = Instant.parse("2026-12-01T03:00:00Z");

    /** 멈춘 시계. */
    @Bean
    @Primary
    Clock fixedClock() {
        return Clock.fixed(NOW, KoreaTime.ZONE);
    }
}
