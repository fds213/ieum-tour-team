package com.ieumtour.member.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.dto.AdminMe;
import com.ieumtour.member.service.AdminAuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 내 정보 API(A-01). 명세: docs/api/member.md 2장. 로그인·로그아웃은 컨트롤러가 아니라 Spring Security가 처리한다
 * ({@code SecurityConfig}, 확인기 {@code AdminAuthenticationProvider}).
 */
@RestController
@RequiredArgsConstructor
public class AdminMeController {

    private final AdminAuthService adminAuthService;

    /** 지금 로그인한 관리자. 화면은 이것으로 로그인 여부와 임시 비밀번호 여부를 가린다(member.md 1.6). */
    @GetMapping("/api/admin/me")
    public ApiResponse<AdminMe> me(@AuthenticationPrincipal LoginAdmin loginAdmin) {
        return ApiResponse.ok(adminAuthService.getMe(loginAdmin.getId()));
    }
}
