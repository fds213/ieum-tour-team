package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.content.dto.NoticeDetail;
import com.ieumtour.content.dto.NoticeListItem;
import com.ieumtour.content.service.NoticeService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** 고객 공지 목록·상세(C-30). */
@RestController
@RequiredArgsConstructor
public class NoticeController {

    private final NoticeService service;

    @GetMapping("/api/notices")
    public ApiResponse<PagedModel<NoticeListItem>> list(@PageableDefault(size = 10) Pageable pageable) {
        return ApiResponse.ok(new PagedModel<>(service.getNotices(pageable)));
    }

    @GetMapping("/api/notices/{id}")
    public ApiResponse<NoticeDetail> get(@PathVariable long id) {
        return ApiResponse.ok(service.getNotice(id));
    }
}
