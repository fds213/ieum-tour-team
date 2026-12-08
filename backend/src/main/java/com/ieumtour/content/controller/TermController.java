package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.content.dto.TermResponse;
import com.ieumtour.content.service.TermService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 고객 약관 조회(C-10, C-41). */
@RestController
@RequiredArgsConstructor
public class TermController {

    private final TermService termService;

    /** 약관 목록(C-10, C-41): 종류별로 시행 중인 최신 판을 조회한다. */
    @GetMapping("/api/terms")
    public ApiResponse<List<TermResponse>> getTerms() {
        return ApiResponse.ok(termService.getCurrentTerms());
    }
}
