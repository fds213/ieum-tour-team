package com.ieumtour.support;

import com.ieumtour.common.util.KoreaTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 시험에서 옮길 수 있는 서버 시계. 「10분이 지나면 잠금이 풀린다」처럼 시간이 흘러야 보이는 규칙을 시험할 때 {@code @Import}한다.
 * 처음 시각은 {@link FixedClockConfig#NOW}이고, 시험마다 {@link MovableClock#reset()}으로 되돌린다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MovableClockConfig {

    /** 서버의 시계({@code ClockConfig}) 대신 쓰인다. */
    @Bean
    @Primary
    MovableClock movableClock() {
        return new MovableClock();
    }

    /** {@link #advance}로 앞으로 옮기는 시계. */
    public static class MovableClock extends Clock {

        private volatile Instant now = FixedClockConfig.NOW;

        /** 처음 시각으로 되돌린다. */
        public void reset() {
            now = FixedClockConfig.NOW;
        }

        /** 이만큼 시간이 흐른 것으로 한다. */
        public void advance(Duration duration) {
            now = now.plus(duration);
        }

        /** 지금 시각. */
        @Override
        public Instant instant() {
            return now;
        }

        /** 한국 시간대. */
        @Override
        public ZoneId getZone() {
            return KoreaTime.ZONE;
        }

        /** 시간대만 바꾼 시계는 쓰지 않는다. */
        @Override
        public Clock withZone(ZoneId zone) {
            throw new UnsupportedOperationException("시험 시계는 시간대를 바꾸지 않는다");
        }
    }
}
