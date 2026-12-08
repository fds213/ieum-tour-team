package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminCategory;
import com.ieumtour.product.dto.AdminCategoryOrderRequest;
import com.ieumtour.product.dto.AdminCategorySaveRequest;
import com.ieumtour.product.service.AdminCategoryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 화면의 카테고리 API (A-10 카테고리로 찾기, A-16 카테고리 관리). 명세: docs/api/product.md.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}). 여기서 따로 확인하지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class AdminCategoryController {

    private final AdminCategoryService adminCategoryService;

    /** 카테고리 나무(A-10 카테고리로 찾기, A-16). 개수가 정해진 목록이라 쪽을 나누지 않는다. */
    @GetMapping("/api/admin/categories")
    public ApiResponse<List<AdminCategory>> categories() {
        return ApiResponse.ok(adminCategoryService.getCategories());
    }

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

    /** 한 단계 안의 순서 바꾸기(A-16 나무에서 끌어 놓기). 응답은 바뀐 뒤의 전체 나무. */
    @PatchMapping("/api/admin/categories/order")
    public ApiResponse<List<AdminCategory>> reorder(
            @AuthenticationPrincipal LoginAdmin admin, @Valid @RequestBody AdminCategoryOrderRequest request) {
        return ApiResponse.ok(adminCategoryService.reorder(request, admin.getId()));
    }

    /** 카테고리 삭제(A-16 수정 칸의 「삭제」). 하위나 상품이 있으면 409. 응답 data는 null. */
    @DeleteMapping("/api/admin/categories/{id}")
    public ApiResponse<Void> delete(@PathVariable @Positive long id) {
        adminCategoryService.delete(id);
        return ApiResponse.ok();
    }
}
