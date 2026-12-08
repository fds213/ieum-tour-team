package com.ieumtour.reservation.dto;

import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.LocalDate;
import java.util.List;

/** 예약 신청 요청(C-10 POST /api/reservations). 칸 하나로 알 수 있는 것만 검사하고, 칸끼리 견주는 것은 서비스가 본다 */
public record ReservationCreateRequest(
        @NotNull @Positive Long departureId,
        @NotNull PaymentPlan paymentPlan,
        @NotNull @PositiveOrZero Long expectedTotalAmount,
        @PositiveOrZero Long expectedDepositAmount,
        @NotBlank @Size(max = 50) String bookerName,
        @NotBlank @Pattern(regexp = "010\\d{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String bookerPhone,
        @NotBlank @Email @Size(max = 100) String bookerEmail,
        @NotEmpty List<@NotNull @Valid TravelerInput> travelers,
        @Size(max = 500) String customerRequest,
        @NotNull List<@NotNull @Positive Long> agreedTermIds,
        @NotNull Boolean cashReceiptRequested
        ) {
    /** 휴대폰의 하이픈·빈칸을 지운다. 검사·저장은 숫자만으로 한다(reservation.md 1.3) */
    public ReservationCreateRequest {
        bookerPhone = bookerPhone == null ? null : bookerPhone.replaceAll("[\\s-]", "");
    }
    /** 여행자 한 명의 입력 */
    public record TravelerInput(
            @NotNull AgeType ageType,
            @NotBlank @Size(max = 50) String name,
            @NotNull @Past LocalDate birthDate,
            @NotNull ReservationTraveler.Gender gender,
            @NotBlank @Pattern(regexp = "010\\d{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String phone,
            // shortcut: 여행자 이메일은 #121로 선택이 됐지만 표(db/05)가 아직 not null이라 필수로 둔다. #97 반영 뒤 @NotBlank를 뺀다
            @NotBlank @Email @Size(max = 100) String email
            ) {
        /** 휴대폰의 하이픈·빈칸을 지운다. 검사·저장은 숫자만으로 한다(reservation.md 1.3) */
        public TravelerInput {
            phone = phone == null ? null : phone.replaceAll("[\\s-]", "");
        }
    }
}
