package com.ieumtour.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 정해진 시간마다 도는 메서드(@Scheduled)를 실행하게 하는 설정. 이것이 없으면 @Scheduled를 붙인 메서드는 불리지 않는다.
 * 예: 조회 확인 저장소(ReservationAccessStore)의 만료 기록 청소(cleanUp, 10분마다).
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
