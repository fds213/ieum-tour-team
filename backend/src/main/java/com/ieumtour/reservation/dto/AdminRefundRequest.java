package com.ieumtour.reservation.dto;

import com.ieumtour.reservation.entity.Refund;
import com.ieumtour.reservation.entity.RefundStatus;
import com.ieumtour.reservation.entity.ReservationStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** A-35 환불 요청 본문(reservation.md). 금액은 소수를 받지 않으려고 BigDecimal로 받아 서비스에서 정수로 바꾼다. */
public final class AdminRefundRequest {

    private AdminRefundRequest() {}

    /** 직접 취소·거절과 환불 등록(POST). 사유는 공백을 지운 뒤 1–500자다. */
    public record Create(
            @NotNull ReservationStatus fromStatus,
            @NotNull ReservationStatus status,
            @NotNull Refund.ReasonType reasonType,
            @NotBlank @Size(max = 500) String reason,
            @NotNull @DecimalMin("1") @DecimalMax("9223372036854775807")
            @Digits(integer = 19, fraction = 0) BigDecimal expectedPaidTotal,
            @NotNull @DecimalMin("0") @DecimalMax("9223372036854775807")
            @Digits(integer = 19, fraction = 0) BigDecimal cancelFee
    ) {
        public Create {
            reason = reason == null ? null : reason.strip();
        }
    }

    /** 이체 완료 기록(PATCH). 계좌 원문은 저장·로그에 남기지 않으므로 toString도 가린다. */
    public record Complete(
            @NotNull RefundStatus fromStatus,
            @NotNull RefundStatus status,
            @NotBlank @Size(max = 50) String refundBank,
            @NotBlank @Pattern(regexp = "\\d{6,20}", message = "계좌번호는 숫자 6–20자로 입력해 주세요.") String refundAccount,
            @NotBlank @Size(max = 50) String refundHolder
    ) {
        public Complete {
            refundBank = refundBank == null ? null : refundBank.strip();
            refundAccount = refundAccount == null ? null : refundAccount.strip();
            refundHolder = refundHolder == null ? null : refundHolder.strip();
        }

        @Override
        public String toString() {
            return "Complete[fromStatus=" + fromStatus + ", status=" + status + "]";
        }
    }
}
