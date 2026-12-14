package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.content.dto.CompanyHistoryResponse;
import com.ieumtour.content.service.CompanyHistoryService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 고객용 회사 연혁(C-40). */
@RestController
@RequiredArgsConstructor
public class CompanyHistoryController {

    private final CompanyHistoryService service;

    @GetMapping("/api/company-histories")
    public ApiResponse<List<CompanyHistoryResponse>> getCompanyHistories() {
        return ApiResponse.ok(service.getCompanyHistories());
    }
}
