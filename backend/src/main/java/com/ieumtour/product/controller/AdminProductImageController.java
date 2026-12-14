package com.ieumtour.product.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.product.dto.AdminProductImageRequest;
import com.ieumtour.product.dto.AdminProductImageResponse;
import com.ieumtour.product.service.AdminProductImageService;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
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
import org.springframework.web.multipart.MultipartFile;

/** 관리자 상품 편집의 이미지 탭(A-13). */
@RestController
@RequestMapping("/api/admin/products/{id}/images")
@RequiredArgsConstructor
public class AdminProductImageController {
    private final AdminProductImageService service;

    /** 대표와 상세 사진을 표시 순서대로 읽는다. */
    @GetMapping
    public ApiResponse<List<AdminProductImageResponse>> list(@PathVariable long id) {
        return ApiResponse.ok(service.list(id));
    }

    /** 사진 한 장을 올린다. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<List<AdminProductImageResponse>> upload(@PathVariable long id,
            @RequestParam("file") List<MultipartFile> files, @AuthenticationPrincipal LoginAdmin admin) throws IOException {
        return ApiResponse.ok(service.upload(id, files, admin.getId()));
    }

    /** 전체 사진의 배치와 대체 글을 저장한다. */
    @PutMapping
    public ApiResponse<List<AdminProductImageResponse>> save(@PathVariable long id,
            @RequestBody List<AdminProductImageRequest> images, @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.save(id, images, admin.getId()));
    }

    /** 선택한 사진 한 장을 지운다. */
    @DeleteMapping("/{imageId}")
    public ApiResponse<List<AdminProductImageResponse>> delete(@PathVariable long id,
            @PathVariable long imageId, @AuthenticationPrincipal LoginAdmin admin) {
        return ApiResponse.ok(service.delete(id, imageId, admin.getId()));
    }
}
