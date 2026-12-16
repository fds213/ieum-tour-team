package com.ieumtour.product.dto;

import com.ieumtour.product.entity.DepartureStatus;
import com.ieumtour.reservation.entity.Refund.ReasonType;
import jakarta.validation.constraints.NotNull;

/**
 * 출발건 행사취소 (A-24). fromStatus는 화면이 본 지금 상태, reasonType은 인원 미달·여행사 사정만(Service가 본다).
 * confirmationDate는 담당자가 직접 입력한 출발일 글({@code YYYY-MM-DD}) — 형식 오류도 칸 이름 confirmationDate로 돌려주려고 글로 받는다.
 */
public record AdminDepartureCancelRequest(
        @NotNull DepartureStatus fromStatus, @NotNull ReasonType reasonType, @NotNull String confirmationDate) {}
