package com.ieumtour.reservation.dto;

import com.ieumtour.common.util.KoreaTime;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Autowired;

/** 서버 시계(Clock)의 시각을 한국 시간대 날짜로 바꿔 오늘 이전인지 확인한다. */
public class PastKoreaDateValidator implements ConstraintValidator<PastKoreaDate, LocalDate> {

    private final Clock clock;

    /** Spring 검증기에서는 서버의 Clock 빈(ClockConfig·시험 시계)을 주입받아 쓴다. */
    @Autowired
    public PastKoreaDateValidator(Clock clock) {
        this.clock = clock;
    }

    /** Spring 밖의 기본 검증기에서는 Bean Validation의 ClockProvider 시계를 쓴다. */
    public PastKoreaDateValidator() {
        this.clock = null;
    }

    /** 값이 비어 있으면 통과시키고, 날짜가 있으면 한국 날짜 기준 오늘보다 앞선 날만 통과시킨다. */
    @Override
    public boolean isValid(LocalDate value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        Clock source = clock != null ? clock : context.getClockProvider().getClock();
        LocalDate today = Instant.now(source).atZone(KoreaTime.ZONE).toLocalDate();
        return value.isBefore(today);
    }
}
