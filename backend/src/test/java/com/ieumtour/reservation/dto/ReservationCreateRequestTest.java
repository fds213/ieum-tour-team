package com.ieumtour.reservation.dto;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.dto.ReservationCreateRequest.TravelerInput;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler.Gender;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class ReservationCreateRequestTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    @DisplayName("하이픈·빈칸이 든 휴대폰은 숫자만 남겨 통과한다")
    void phoneWithHyphenPasses() {
        ReservationCreateRequest request = request("010-1234 5678", traveler("010 1234-5678", LocalDate.of(1985, 3, 2)));

        assertThat(validator.validate(request)).isEmpty();
        assertThat(request.bookerPhone()).isEqualTo("01012345678");
        assertThat(request.travelers().get(0).phone()).isEqualTo("01012345678");
    }

    @Test
    @DisplayName("010으로 시작하는 11자리가 아니면 휴대폰 칸 오류다")
    void invalidPhone() {
        assertThat(fields(request("010-1234-567", validTraveler()))).containsExactly("bookerPhone");
        assertThat(fields(request("011-1234-5678", validTraveler()))).containsExactly("bookerPhone");
        assertThat(fields(request("01012345678", traveler("02-123-4567", LocalDate.of(1985, 3, 2)))))
                .containsExactly("travelers[0].phone");
    }

    @Test
    @DisplayName("여행자 생년월일이 오늘 이후면 travelers[0].birthDate 칸 오류다")
    void futureBirthDate() {
        ReservationCreateRequest request = request("01012345678",
                traveler("01012345678", LocalDate.now(KoreaTime.ZONE).plusDays(1)));

        assertThat(fields(request)).containsExactly("travelers[0].birthDate");
    }

    @Test
    @DisplayName("UTC JVM에서 한국 날짜가 자정을 넘긴 시각이면 한국 기준 어제 생년월일은 통과하고 오늘·내일은 거절한다")
    void birthDateFollowsKoreaDateEvenOnUtcJvm() {
        TimeZone original = TimeZone.getDefault();
        // 한국 시각 2026-12-15 01:00 = UTC 2026-12-14 16:00
        Clock utcClock = Clock.fixed(Instant.parse("2026-12-14T16:00:00Z"), ZoneOffset.UTC);
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            try (ValidatorFactory utcFactory = Validation.byDefaultProvider().configure()
                    .clockProvider(() -> utcClock)
                    .buildValidatorFactory()) {
                Validator utcValidator = utcFactory.getValidator();

                assertThat(fields(utcValidator, request("01012345678",
                        traveler("01012345678", LocalDate.of(2026, 12, 14))))).isEmpty();
                assertThat(fields(utcValidator, request("01012345678",
                        traveler("01012345678", LocalDate.of(2026, 12, 15)))))
                        .containsExactly("travelers[0].birthDate");
                assertThat(fields(utcValidator, request("01012345678",
                        traveler("01012345678", LocalDate.of(2026, 12, 16)))))
                        .containsExactly("travelers[0].birthDate");
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "80000"})
    @DisplayName("예상 총액과 예약금이 0 이상의 정수면 통과한다")
    void integerExpectedAmountsPass(String amount) {
        ReservationCreateRequest request = new ReservationCreateRequest(
                302L, PaymentPlan.DEPOSIT, null, new BigDecimal(amount), new BigDecimal(amount),
                "김이음", "01012345678", "ieum@example.com",
                List.of(validTraveler()), null, List.of(1L), false, null);

        assertThat(fields(request)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"80000.9", "80000.0", "-0.9"})
    @DisplayName("예상 총액이 소수이거나 음수 소수면 expectedTotalAmount 칸 오류다")
    void rejectsDecimalExpectedTotalAmount(String amount) {
        ReservationCreateRequest request = new ReservationCreateRequest(
                302L, PaymentPlan.FULL, null, new BigDecimal(amount), null,
                "김이음", "01012345678", "ieum@example.com",
                List.of(validTraveler()), null, List.of(1L), false, null);

        assertThat(fields(request)).containsOnly("expectedTotalAmount");
    }

    @ParameterizedTest
    @ValueSource(strings = {"20000.9", "20000.0", "-0.9"})
    @DisplayName("예상 예약금이 소수이거나 음수 소수면 expectedDepositAmount 칸 오류다")
    void rejectsDecimalExpectedDepositAmount(String amount) {
        ReservationCreateRequest request = new ReservationCreateRequest(
                302L, PaymentPlan.DEPOSIT, null, BigDecimal.valueOf(80_000L), new BigDecimal(amount),
                "김이음", "01012345678", "ieum@example.com",
                List.of(validTraveler()), null, List.of(1L), false, null);

        assertThat(fields(request)).containsOnly("expectedDepositAmount");
    }

    @Test
    @DisplayName("여행자가 없으면 travelers 칸 오류다")
    void emptyTravelers() {
        ReservationCreateRequest request = new ReservationCreateRequest(
                302L, PaymentPlan.FULL, null, BigDecimal.valueOf(1_028_000L), null, "김이음", "01012345678", "ieum@example.com",
                List.of(), null, List.of(1L), false, null);

        assertThat(fields(request)).containsExactly("travelers");
    }

    @Test
    @DisplayName("현금영수증 신청 여부가 없으면 cashReceiptRequested 칸 오류다")
    void missingCashReceiptRequested() {
        ReservationCreateRequest request = new ReservationCreateRequest(
                302L, PaymentPlan.FULL, null, BigDecimal.valueOf(1_028_000L), null, "김이음", "01012345678", "ieum@example.com",
                List.of(validTraveler()), null, List.of(1L), null, null);

        assertThat(fields(request)).containsExactly("cashReceiptRequested");
    }

    // 예약자 휴대폰과 여행자 한 명 말고는 올바른 요청을 만든다.
    private static ReservationCreateRequest request(String bookerPhone, TravelerInput traveler) {
        return new ReservationCreateRequest(
                302L, PaymentPlan.DEPOSIT, null, BigDecimal.valueOf(1_028_000L), BigDecimal.valueOf(250_000L),
                "김이음", bookerPhone, "ieum@example.com",
                List.of(traveler), "창가 쪽 자리를 부탁드립니다.", List.of(1L, 3L), true, null);
    }

    // 휴대폰과 생년월일 말고는 올바른 여행자를 만든다.
    private static TravelerInput traveler(String phone, LocalDate birthDate) {
        return new TravelerInput(AgeType.ADULT, "김이음", birthDate, Gender.FEMALE, phone, "ieum@example.com");
    }

    // 올바른 여행자.
    private static TravelerInput validTraveler() {
        return traveler("01012345678", LocalDate.of(1985, 3, 2));
    }

    // 검사에 걸린 칸 이름들.
    private static List<String> fields(ReservationCreateRequest request) {
        return fields(validator, request);
    }

    // 지정한 검증기로 검사에 걸린 칸 이름들.
    private static List<String> fields(Validator targetValidator, ReservationCreateRequest request) {
        Set<ConstraintViolation<ReservationCreateRequest>> violations = targetValidator.validate(request);
        return violations.stream().map(v -> v.getPropertyPath().toString()).sorted().toList();
    }
}
