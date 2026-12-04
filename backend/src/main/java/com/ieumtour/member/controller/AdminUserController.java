package com.ieumtour.member.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.member.dto.AdminUserCreateRequest;
import com.ieumtour.member.dto.AdminUserListItem;
import com.ieumtour.member.dto.AdminUserStatusRequest;
import com.ieumtour.member.dto.AdminUserTemporaryPassword;
import com.ieumtour.member.service.AdminUserService;
import com.ieumtour.member.service.MemberErrorCode;
import jakarta.validation.Valid;
import java.util.List;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 계정 관리 API(A-47). 명세: docs/api/member.md 2장 A-47. 권한은 SUPER지만 MVP는 모두 SUPER라 로그인한 관리자면 된다(1.2).
 * 임시 비밀번호가 담긴 응답은 Spring Security가 붙이는 {@code Cache-Control: no-store}로 브라우저에 저장되지 않는다(1.4).
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    /** 계정 목록. */
    @GetMapping("/api/admin/admin-users")
    public ApiResponse<List<AdminUserListItem>> list() {
        return ApiResponse.ok(adminUserService.list());
    }

    /**
     * 계정을 추가하고 임시 비밀번호를 한 번만 돌려준다. 같은 아이디를 두 관리자가 동시에 추가해 늦은 쪽이 아이디의 고유 제약에 걸리면,
     * 같은 아이디가 정말 생겼는지 다시 보고 409로 바꾼다 — 트랜잭션이 끝난 뒤라 서비스 밖에서 본다.
     */
    @PostMapping("/api/admin/admin-users")
    public ApiResponse<AdminUserTemporaryPassword> create(
            @AuthenticationPrincipal LoginAdmin loginAdmin, @Valid @RequestBody AdminUserCreateRequest request) {
        try {
            return ApiResponse.ok(whenRowsFree(
                    () -> adminUserService.create(loginAdmin, request.loginId(), request.name())));
        } catch (DataIntegrityViolationException e) {
            if (adminUserService.loginIdExists(request.loginId())) {
                throw new BusinessException(MemberErrorCode.ADMIN_USER_LOGIN_ID_DUPLICATE);
            }
            throw e;
        }
    }

    /** 다른 관리자의 비밀번호를 초기화하고 새 임시 비밀번호를 한 번만 돌려준다. */
    @PostMapping("/api/admin/admin-users/{id}/password-reset")
    public ApiResponse<AdminUserTemporaryPassword> resetPassword(
            @AuthenticationPrincipal LoginAdmin loginAdmin, @PathVariable("id") long id) {
        return ApiResponse.ok(whenRowsFree(() -> adminUserService.resetPassword(loginAdmin, id)));
    }

    /** 다른 관리자 계정을 사용 중지하거나 다시 사용으로 바꾼다. */
    @PatchMapping("/api/admin/admin-users/{id}/status")
    public ApiResponse<Void> changeStatus(
            @AuthenticationPrincipal LoginAdmin loginAdmin,
            @PathVariable("id") long id,
            @Valid @RequestBody AdminUserStatusRequest request) {
        whenRowsFree(() -> {
            adminUserService.changeStatus(loginAdmin, id, request.status());
            return null;
        });
        return ApiResponse.ok();
    }

    /**
     * 서비스를 부른다. 계정 행을 3초 안에 잠그지 못하면 409 ADMIN_USER_BUSY(아무것도 바뀌지 않았다 — member.md 1.3). 트랜잭션이 끝난 뒤라
     * 서비스 밖에서 받는다(비밀번호 바꾸기와 같은 방법).
     */
    private static <T> T whenRowsFree(Supplier<T> work) {
        try {
            return work.get();
        } catch (PessimisticLockingFailureException e) {
            log.warn("관리자 계정 행을 잠그지 못해 계정 관리 요청을 거절했습니다");
            throw new BusinessException(MemberErrorCode.ADMIN_USER_BUSY);
        }
    }
}
