package com.ieumtour.common.config;

import com.ieumtour.common.util.KoreaTime;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 서버의 시계. "지금"과 "오늘"이 필요한 곳은 {@code LocalDate.now()} 대신 이 시계를 주입받아 {@code LocalDate.now(clock)}을
 * 쓴다. 시험에서 시계를 고정해 마감 시각 같은 경계를 확인할 수 있다(src/test/.../FixedClockConfig).
 */
@Configuration
public class ClockConfig {

    /** 한국 시간대의 시계. 서버가 UTC로 도는 곳에 배포돼도 "오늘"은 한국 날짜다. */
    @Bean
    Clock clock() {
        return Clock.system(KoreaTime.ZONE);
    }
}
