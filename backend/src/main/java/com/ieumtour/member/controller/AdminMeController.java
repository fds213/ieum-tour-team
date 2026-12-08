package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.exception.CommonErrorCode;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.dto.AdminMe;
import com.ieumtour.member.dto.AdminPasswordChangeRequest;
import com.ieumtour.member.service.AdminAuthService;
import com.ieumtour.member.service.AdminAuthService.PasswordChangeOutcome;
import com.ieumtour.member.service.AdminAuthService.PasswordChangeResult;
import com.ieumtour.member.service.AdminSessions;
import com.ieumtour.member.service.MemberErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Optional;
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
     * 지금 비밀번호가 틀렸을 때 더한 횟수가 남는다. 바꿨으면 이 세션에 새 판 번호의 로그인 정보를 저장하고 세션 번호를 새로 바꿔, 이
     * 세션만 남고 같은 관리자의 다른 세션은 다음 요청에서 끝난다(member.md 1.5, 이슈 #82). 실패하면 세션 번호는 그대로다. 계정 행을
     * 3초 안에 잠그지 못한 것은 여기서 받는다(로그인 확인기와 같은 방법).
     *
     * <p>같은 세션의 비밀번호 바꾸기 둘이 겹치면(탭 둘·다시 보내기), 뒤 요청은 행을 기다리는 사이 앞 요청이 판 번호를 올려 「세션을 더 쓸 수
     * 없음」을 받는다. 그때 세션에 앞 요청이 저장한 새 로그인 정보가 있으면 세션을 끝내지 않고, 앞 요청 뒤에 온 요청처럼 그 정보로 한 번 더
     * 본다 — 세션 확인 필터와 같은 규칙이다. 지금 비밀번호가 이미 바뀌었으니 보통은 「지금 비밀번호가 맞지 않음」이다.
     */
    @PutMapping("/api/admin/me/password")
    public ApiResponse<Void> changePassword(
            @AuthenticationPrincipal LoginAdmin loginAdmin,
            @Valid @RequestBody AdminPasswordChangeRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        PasswordChangeResult result = changePassword(loginAdmin, request);
        if (result.outcome() == PasswordChangeOutcome.SESSION_ENDED) {
            Optional<LoginAdmin> newer = AdminSessions.newerStoredLoginAdmin(httpRequest, loginAdmin);
            if (newer.isPresent()) {
                result = changePassword(newer.get(), request);
            }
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

    /** 서비스를 부른다. 계정 행을 3초 안에 잠그지 못하면 409(아무것도 바뀌지 않았다). */
    private PasswordChangeResult changePassword(LoginAdmin loginAdmin, AdminPasswordChangeRequest request) {
        try {
            return adminAuthService.changePassword(loginAdmin, request.currentPassword(), request.newPassword());
        } catch (PessimisticLockingFailureException e) {
            log.warn("관리자 계정 행을 잠그지 못해 비밀번호 바꾸기를 거절했습니다");
            throw new BusinessException(MemberErrorCode.ADMIN_USER_BUSY);
        }
    }
}
