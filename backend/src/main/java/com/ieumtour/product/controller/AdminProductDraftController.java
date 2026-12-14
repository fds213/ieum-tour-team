package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminProductDraftListItem;
import com.ieumtour.product.dto.AdminProductDraftResponse;
import com.ieumtour.product.dto.AdminProductDraftSaveRequest;
import com.ieumtour.product.dto.AdminProductDraftSaveResponse;
import com.ieumtour.product.service.AdminProductDraftService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A-11 관리자 상품 임시저장 API. */
@RestController
@RequestMapping("/api/admin/product-drafts")
@RequiredArgsConstructor
public class AdminProductDraftController {

    private final AdminProductDraftService draftService;

    /** 등록 전 임시저장을 최근 저장 순으로 쪽마다 돌려준다. */
    @GetMapping
    public ApiResponse<PagedModel<AdminProductDraftListItem>> list(
            Pageable pageable,
            @RequestParam(name = "sort", required = false) @Null(message = "지원하지 않는 정렬입니다.") String sort) {
        return ApiResponse.ok(new PagedModel<>(draftService.list(pageable)));
    }

    /** 하나를 열어 보관한 폼과 등록된 상품 번호를 돌려준다. */
    @GetMapping("/{id}")
    public ApiResponse<AdminProductDraftResponse> get(@PathVariable @Positive long id) {
        return ApiResponse.ok(draftService.get(id));
    }

    /** 로그인한 관리자 번호를 기록하고 새 임시저장을 만든다. */
    @PostMapping
    public ApiResponse<AdminProductDraftSaveResponse> create(
            @AuthenticationPrincipal LoginAdmin admin, @Valid @RequestBody AdminProductDraftSaveRequest request) {
        return ApiResponse.ok(draftService.create(request, admin.getId()));
    }

    /** 등록 전 임시저장을 로그인한 관리자가 덮어쓴다. */
    @PutMapping("/{id}")
    public ApiResponse<AdminProductDraftSaveResponse> update(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminProductDraftSaveRequest request) {
        return ApiResponse.ok(draftService.update(id, request, admin.getId()));
    }

    /** 등록 전 임시저장을 버린다. */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable @Positive long id) {
        draftService.delete(id);
        return ApiResponse.ok(null);
    }
}
