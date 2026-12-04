package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.dto.AdminMe;
import com.ieumtour.member.dto.AdminPasswordChangeRequest;
import com.ieumtour.member.service.AdminAuthService;
import com.ieumtour.member.service.AdminAuthService.PasswordChangeResult;
import com.ieumtour.member.service.AdminSessions;
import com.ieumtour.member.service.MemberErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 내 정보·비밀번호 바꾸기 API(A-01). 명세: docs/api/member.md 2장. 로그인·로그아웃은 컨트롤러가 아니라 Spring Security가
 * 처리한다({@code SecurityConfig}, 확인기 {@code AdminAuthenticationProvider}).
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AdminMeController {

    private final AdminAuthService adminAuthService;

    /** 지금 로그인한 관리자. 화면은 이것으로 로그인 여부와 임시 비밀번호 여부를 가린다(member.md 1.6). */
    @GetMapping("/api/admin/me")
    public ApiResponse<AdminMe> me(@AuthenticationPrincipal LoginAdmin loginAdmin) {
        return ApiResponse.ok(adminAuthService.getMe(loginAdmin.getId()));
    }

    /**
     * 내 비밀번호를 바꾼다(member.md A-01 비밀번호 바꾸기). 서비스의 트랜잭션이 끝난(커밋된) 뒤에 결과를 보고 응답을 정한다 — 그래야
     * 지금 비밀번호가 틀렸을 때 더한 횟수가 남는다. 바꿨으면 이 세션에 새 판 번호의 로그인 정보를 저장해, 이 세션만 남고 같은 관리자의
     * 다른 세션은 다음 요청에서 끝난다(member.md 1.5). 계정 행을 3초 안에 잠그지 못한 것은 여기서 받는다(로그인 확인기와 같은 방법).
     */
    @PutMapping("/api/admin/me/password")
    public ApiResponse<Void> changePassword(
            @AuthenticationPrincipal LoginAdmin loginAdmin,
            @Valid @RequestBody AdminPasswordChangeRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        PasswordChangeResult result;
        try {
            result = adminAuthService.changePassword(loginAdmin, request.currentPassword(), request.newPassword());
        } catch (PessimisticLockingFailureException e) {
            log.warn("관리자 계정 행을 잠그지 못해 비밀번호 바꾸기를 거절했습니다");
            throw new BusinessException(MemberErrorCode.ADMIN_USER_BUSY);
        }
        switch (result.outcome()) {
            case CHANGED -> AdminSessions.replace(httpRequest, httpResponse, result.loginAdmin());
            case SESSION_ENDED -> {
                AdminSessions.end(httpRequest);
                throw new BusinessException(CommonErrorCode.UNAUTHORIZED);
            }
            case INVALID_NEW_PASSWORD -> throw BusinessException.invalidField("newPassword", result.reason());
            case CURRENT_PASSWORD_MISMATCH -> throw new BusinessException(MemberErrorCode.ADMIN_CURRENT_PASSWORD_MISMATCH);
        }
        return ApiResponse.ok();
    }
}
