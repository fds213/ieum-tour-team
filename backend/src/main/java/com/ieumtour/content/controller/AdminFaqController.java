package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.security.LoginAdmin;
import com.ieumtour.content.dto.AdminFaq;
import com.ieumtour.content.dto.AdminFaqOrderRequest;
import com.ieumtour.content.dto.AdminFaqSaveRequest;
import com.ieumtour.content.dto.AdminFaqUpdateRequest;
import com.ieumtour.content.service.AdminFaqService;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/** 관리자 FAQ 관리(A-41). */
@RestController
@RequestMapping("/api/admin/faqs")
@RequiredArgsConstructor
public class AdminFaqController {

    private final AdminFaqService service;

    /** 숨긴 항목까지 표시 순서대로 조회한다. */
    @GetMapping
    public ApiResponse<List<AdminFaq>> list() {
        return ApiResponse.ok(service.list());
    }

    /** 새 FAQ를 등록한다. */
    @PostMapping
    public ApiResponse<AdminFaq> create(@AuthenticationPrincipal LoginAdmin admin, @RequestBody JsonNode body) {
        return ApiResponse.ok(service.create(AdminFaqSaveRequest.read(body), admin.getId()));
    }

    /** 조회 당시 수정 시각을 확인한 뒤 FAQ를 고친다. */
    @PutMapping("/{id}")
    public ApiResponse<AdminFaq> update(
            @PathVariable @Positive long id, @AuthenticationPrincipal LoginAdmin admin, @RequestBody JsonNode body) {
        return ApiResponse.ok(service.update(id, AdminFaqUpdateRequest.read(body), admin.getId()));
    }

    /** 이전 목록과 새 순서를 받아 전체 FAQ를 다시 정렬한다. */
    @PatchMapping("/order")
    public ApiResponse<List<AdminFaq>> reorder(@RequestBody JsonNode body) {
        return ApiResponse.ok(service.reorder(AdminFaqOrderRequest.read(body)));
    }

    /** 조회 당시 수정 시각과 일치하는 FAQ를 삭제한다. */
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@PathVariable @Positive long id, @RequestParam String updatedAt) {
        service.delete(id, AdminFaqUpdateRequest.readUpdatedAt(updatedAt));
        return ApiResponse.ok();
    }
}
