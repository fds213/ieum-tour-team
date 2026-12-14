package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminProductEditResponse;
import com.ieumtour.product.dto.AdminProductListItem;
import com.ieumtour.product.dto.AdminProductSearchCondition;
import com.ieumtour.product.dto.AdminProductSaveResponse;
import com.ieumtour.product.dto.AdminProductStatusRequest;
import com.ieumtour.product.dto.ProductBasicInfoRequest;
import com.ieumtour.product.dto.ProductDetailUpdateRequest;
import com.ieumtour.product.service.AdminProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 관리자 화면의 상품 API. 명세: docs/api/product.md 3장.
 * 주소가 {@code /api/admin/**}라서 관리자로 로그인해야 부를 수 있다({@code SecurityConfig}). 여기서 따로 확인하지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class AdminProductController {

    private final AdminProductService adminProductService;

    /** 상품 목록(A-10): {@code ?q=제주&status=ON_SALE&status=DRAFT&page=0&size=10&sort=displayOrder,asc} */
    @GetMapping("/api/admin/products")
    public ApiResponse<PagedModel<AdminProductListItem>> list(
            AdminProductSearchCondition condition, Pageable pageable) {
        return ApiResponse.ok(new PagedModel<>(adminProductService.getProducts(condition, pageable)));
    }

    /** A-11·A-12에서 편집할 상품의 기존 기본정보와 상세내용을 읽는다. */
    @GetMapping("/api/admin/products/{id}")
    public ApiResponse<AdminProductEditResponse> get(@PathVariable @Positive long id) {
        return ApiResponse.ok(adminProductService.getProductForEdit(id));
    }

    /** 상품 등록(A-11). 로그인한 관리자의 번호를 작성자·수정자 기록에 쓴다. */
    @PostMapping("/api/admin/products")
    public ApiResponse<AdminProductSaveResponse> create(
            @AuthenticationPrincipal LoginAdmin admin, @Valid @RequestBody ProductBasicInfoRequest request) {
        return ApiResponse.ok(adminProductService.create(request, admin.getId()));
    }

    /** 상품 목록과 수정 화면에서 판매상태만 바꾼다(A-10·A-11). */
    @PatchMapping("/api/admin/products/{id}/status")
    public ApiResponse<Void> changeStatus(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminProductStatusRequest request) {
        adminProductService.changeStatus(id, request, admin.getId());
        return ApiResponse.ok();
    }

    /** 상품 기본정보 수정(A-11). 주소의 상품만 수정하고 로그인한 관리자를 수정자로 기록한다. */
    @PutMapping("/api/admin/products/{id}")
    public ApiResponse<AdminProductSaveResponse> update(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody ProductBasicInfoRequest request) {
        return ApiResponse.ok(adminProductService.update(id, request, admin.getId()));
    }

    /** 상품 상세내용 수정(A-12). 여섯 칸을 걸러 저장하고 로그인한 관리자를 수정자로 기록한다. 기본정보는 그대로다. */
    @PutMapping("/api/admin/products/{id}/detail")
    public ApiResponse<AdminProductSaveResponse> updateDetail(
            @PathVariable @Positive long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @RequestBody ProductDetailUpdateRequest request) {
        return ApiResponse.ok(adminProductService.updateDetail(id, request, admin.getId()));
    }
}
