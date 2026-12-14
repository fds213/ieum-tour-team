package com.ieumtour.reservation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.Locale;

/** 비회원 예약 조회 확인 요청(C-12 POST /api/reservations/lookup) */
public record ReservationLookupRequest(
        @NotNull @Pattern(regexp = "IE-\\d{6}-[A-Z0-9]{6}", message = "예약번호를 확인해 주세요. 예: IE-261124-K7M3Q9") String reservationNo,
        @NotBlank @Pattern(regexp = "010\\d{8}", message = "010으로 시작하는 휴대폰 번호 11자리를 입력해 주세요.") String bookerPhone
) {
    /** 예약번호는 앞뒤 빈칸을 지워 대문자로, 휴대폰은 숫자만 남긴다. 실패 횟수도 이 값으로 센다(reservation.md 1.1·1.3) */
    public ReservationLookupRequest {
        reservationNo = reservationNo == null ? null : reservationNo.strip().toUpperCase(Locale.ROOT);
        bookerPhone = bookerPhone == null ? null : bookerPhone.replaceAll("[\\s-]", "");
    }
}
