package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.Payment;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class AdminPaymentRequest {

    private AdminPaymentRequest() {}

    public record Register(
            @NotNull Payment.Type paymentType,
            @NotNull @DecimalMin("1") @DecimalMax("9223372036854775807")
            @Digits(integer = 19, fraction = 0) BigDecimal amount,
            @NotBlank String depositorName,
            @NotNull OffsetDateTime paidAt,
            @NotNull UUID requestId
    ) {}

    public record Void(@NotBlank @Size(max = 500) String reason) {
        public Void {
            reason = reason == null ? null : reason.strip();
        }
    }
}
