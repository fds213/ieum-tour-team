package com.ieumtour.member.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.member.dto.AdminDashboardResponse;
import com.ieumtour.member.service.AdminDashboardService;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AdminDashboardController {

    private final AdminDashboardService dashboard;
    private final Clock clock;

    /** A-02의 카드와 목록에 응답 시각과 같은 초 단위 기준을 쓴다. */
    @GetMapping("/api/admin/dashboard")
    public ApiResponse<AdminDashboardResponse> dashboard() {
        return ApiResponse.ok(dashboard.readDashboard(clock.instant().truncatedTo(ChronoUnit.SECONDS)));
    }
}
