package com.ieumtour.reservation.dto;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.entity.PaymentMethod;
import com.ieumtour.reservation.entity.PaymentPlan;
import com.ieumtour.reservation.entity.ReservationTraveler;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

import java.time.LocalDate;
import java.util.List;
import tools.jackson.databind.JsonNode;

/** 예약 신청 요청(C-10 POST /api/reservations). 칸 하나로 알 수 있는 것만 검사하고, 칸끼리 견주는 것은 서비스가 본다. 예상 금액은 소수를 받지 않으려고 BigDecimal로 받아 검사한다. */
public record ReservationCreateRequest(
        @NotNull @Positive Long departureId,
        @NotNull PaymentPlan paymentPlan,
        @Pattern(regexp = "BANK_TRANSFER|CARD", message = "결제 수단을 다시 선택해 주세요.") String paymentMethod,
        @NotNull @DecimalMin("0") @DecimalMax("9223372036854775807")
        @Digits(integer = 19, fraction = 0, message = "원 단위 정수로 입력해 주세요.") BigDecimal expectedTotalAmount,
        @DecimalMin("0") @DecimalMax("9223372036854775807")
        @Digits(integer = 19, fraction = 0, message = "원 단위 정수로 입력해 주세요.") BigDecimal expectedDepositAmount,
        @NotBlank @Size(max = 50) String bookerName,
        @NotBlank @Pattern(regexp = "010\\d{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String bookerPhone,
        @NotBlank @Email @Size(max = 100) String bookerEmail,
        @NotEmpty @Size(max = 99, message = "한 번에 최대 99명까지 신청할 수 있습니다. 인원을 줄여 주세요.")
        List<@NotNull @Valid TravelerInput> travelers,
        @Size(max = 500) String customerRequest,
        @NotNull List<@NotNull @Positive Long> agreedTermIds,
        @NotNull Boolean cashReceiptRequested,
        JsonNode options
        ) {
    /** 결제 수단이 빠진 기존 신청은 무통장으로 받고 휴대폰은 숫자만 남긴다. */
    public ReservationCreateRequest {
        if (paymentMethod == null) {
            paymentMethod = PaymentMethod.BANK_TRANSFER.name();
        }
        bookerPhone = bookerPhone == null ? null : bookerPhone.replaceAll("[\\s-]", "");
    }
    /** 좌석 확보 전에 입력 형식과 성인·아동 기준 수량을 검사한다. */
    public ReservationOptionInput selectedOption(int eligiblePax) {
        if (options == null || options.isNull() || (options.isArray() && options.isEmpty())) {
            return null;
        }
        if (!options.isArray() || options.size() != 1 || options.get(0).isNull()) {
            throw BusinessException.invalidField("options", "1인실 옵션은 한 종류만 선택할 수 있습니다.");
        }

        JsonNode option = options.get(0);
        JsonNode id = option.path("optionId");
        if (!id.isIntegralNumber() || !id.canConvertToLong() || id.longValue() < 1) {
            throw BusinessException.invalidField("options[0].optionId", "옵션 번호는 양의 정수여야 합니다.");
        }
        JsonNode qty = option.path("qty");
        if (!qty.isIntegralNumber() || qty.bigIntegerValue().signum() < 1) {
            throw BusinessException.invalidField("options[0].qty", "옵션 수량은 양의 정수여야 합니다.");
        }
        if (!qty.canConvertToInt() || qty.intValue() > Math.min(eligiblePax, 99)) {
            throw BusinessException.invalidField("options", "1인실 수량은 성인과 아동의 합계 이하여야 합니다.");
        }
        return new ReservationOptionInput(id.longValue(), qty.intValue());
    }

    public record ReservationOptionInput(long optionId, int qty) {}

    /** 여행자 한 명의 입력 */
    public record TravelerInput(
            @NotNull AgeType ageType,
            @NotBlank @Size(max = 50) String name,
            @NotNull @PastKoreaDate LocalDate birthDate,
            @NotNull ReservationTraveler.Gender gender,
            @NotBlank @Pattern(regexp = "010\\d{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String phone,
            @Email @Size(max = 100) String email
            ) {
        /** 휴대폰의 하이픈·빈칸을 지우고, 빈 이메일은 미입력으로 처리한다. */
        public TravelerInput {
            phone = phone == null ? null : phone.replaceAll("[\\s-]", "");
            if ("".equals(email)) {
                email = null;
            }
        }
    }
}
