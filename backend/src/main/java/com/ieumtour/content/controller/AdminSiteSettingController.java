package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.content.dto.AdminSiteSettingsResponse;
import com.ieumtour.content.dto.AdminSiteSettingsUpdateRequest;
import com.ieumtour.content.service.AdminSiteSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/site-settings")
@RequiredArgsConstructor
public class AdminSiteSettingController {

    private final AdminSiteSettingService service;

    /** 사이트 설정 화면(A-49)에 표시할 값을 조회한다. */
    @GetMapping
    public ApiResponse<AdminSiteSettingsResponse> get() {
        return ApiResponse.ok(service.get());
    }

    /** 로그인한 관리자의 번호로 편집 가능한 설정 전체를 저장한다. */
    @PutMapping
    public ApiResponse<AdminSiteSettingsResponse> update(
            @AuthenticationPrincipal LoginAdmin admin, @RequestBody AdminSiteSettingsUpdateRequest request) {
        return ApiResponse.ok(service.update(request, admin.getId()));
    }
}
