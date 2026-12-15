package com.ieumtour.reservation.dto;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** 한국 날짜 기준 오늘보다 앞선 날짜인지 검사한다. JVM 시간대가 UTC여도 한국 시간대로 판단한다. */
@Documented
@Constraint(validatedBy = PastKoreaDateValidator.class)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface PastKoreaDate {

    String message() default "오늘 이전 날짜를 입력해 주세요.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
