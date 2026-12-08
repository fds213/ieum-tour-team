package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.content.dto.SiteSettings;
import com.ieumtour.content.service.SiteSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class SiteSettingController {

    private final SiteSettingService siteSettingService;

    /** 머리글·바닥글·상담 화면에 쓰는 공개 설정을 조회한다. */
    @GetMapping("/api/site-settings")
    public ApiResponse<SiteSettings> getSiteSettings() {
        return ApiResponse.ok(siteSettingService.getPublicSettings());
    }
}
