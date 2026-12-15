package com.ieumtour.content.controller;

import com.ieumtour.common.exception.BusinessException;
import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.content.dto.AdminNoticeDetail;
import com.ieumtour.content.dto.AdminNoticeListItem;
import com.ieumtour.content.service.AdminNoticeService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 관리자 공지사항 관리(A-40). */
@RestController
@RequestMapping("/api/admin/notices")
@RequiredArgsConstructor
public class AdminNoticeController {

    private final AdminNoticeService service;

    /** 공개·숨김 공지를 서버가 정한 순서로 한 쪽 조회한다. */
    @GetMapping
    public ApiResponse<PagedModel<AdminNoticeListItem>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String sort) {
        if (sort != null) {
            throw BusinessException.invalidField("sort", "공지 목록은 상단고정 공지부터 최신 등록순으로 표시합니다.");
        }
        return ApiResponse.ok(new PagedModel<>(service.getNotices(page, size)));
    }

    /** 수정 화면에 필요한 공지의 본문과 공개 설정을 조회한다. */
    @GetMapping("/{id}")
    public ApiResponse<AdminNoticeDetail> get(@PathVariable long id) {
        return ApiResponse.ok(service.getNotice(id));
    }
}
