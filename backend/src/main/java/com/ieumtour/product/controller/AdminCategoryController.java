package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminCategory;
import com.ieumtour.product.dto.AdminCategorySaveRequest;
import com.ieumtour.product.service.AdminCategoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 화면의 카테고리 관리 API (A-16). 명세: docs/api/product.md. 나무 조회는 아직 {@code AdminProductController}에 있다.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}). 여기서 따로 확인하지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class AdminCategoryController {

    private final AdminCategoryService adminCategoryService;

    /** 카테고리 등록(A-16 「+ 최상위 추가」·「+ 하위 추가」). 로그인한 관리자를 작성자·수정자로 기록한다. */
    @PostMapping("/api/admin/categories")
    public ApiResponse<AdminCategory> create(
            @AuthenticationPrincipal LoginAdmin admin, @Valid @RequestBody AdminCategorySaveRequest request) {
        return ApiResponse.ok(adminCategoryService.create(request, admin.getId()));
    }

    /** 카테고리 수정(A-16 수정 칸의 「저장」). 로그인한 관리자를 수정자로 기록한다. */
    @PutMapping("/api/admin/categories/{id}")
    public ApiResponse<AdminCategory> update(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminCategorySaveRequest request) {
        return ApiResponse.ok(adminCategoryService.update(id, request, admin.getId()));
    }
}
