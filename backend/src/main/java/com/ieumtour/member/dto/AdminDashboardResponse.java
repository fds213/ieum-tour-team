package com.ieumtour.member.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** 관리자 대시보드(A-02). 카드 건수는 아래 두 목록의 길이 제한과 무관하다. */
public record AdminDashboardResponse(
        OffsetDateTime asOf,
        long requestedCount,
        OffsetDateTime oldestRequestedAt,
        long todayCount,
        long overdueDepositCount,
        long balanceDueSoonCount,
        long cancelRequestedCount,
        OffsetDateTime oldestCancelRequestedAt,
        long refundPendingCount,
        List<DashboardRequestItem> requests,
        List<DashboardDepartureItem> departures) {}
