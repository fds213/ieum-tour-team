package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminSingleRoomOption;
import com.ieumtour.product.dto.AdminSingleRoomOptionRequest;
import com.ieumtour.product.service.ProductOptionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A-15 상품별 1인실 옵션 관리자 API. 관리자 권한과 CSRF는 공통 설정을 따른다. */
@RestController
@RequestMapping("/api/admin/products/{id}/single-room-option")
@RequiredArgsConstructor
public class AdminProductOptionController {

    private final ProductOptionService productOptionService;

    /** 상품에 저장된 옵션을 조회한다. */
    @GetMapping
    public ApiResponse<AdminSingleRoomOption> get(@PathVariable long id) {
        return ApiResponse.ok(productOptionService.getAdminSingleRoomOption(id));
    }

    /** 옵션 설정을 한 번에 저장하고 로그인한 관리자를 수정자로 남긴다. */
    @PutMapping
    public ApiResponse<AdminSingleRoomOption> save(
            @PathVariable long id,
            @AuthenticationPrincipal LoginAdmin admin,
            @Valid @RequestBody AdminSingleRoomOptionRequest request) {
        return ApiResponse.ok(productOptionService.saveSingleRoomOption(id, request, admin.getId()));
    }
}
