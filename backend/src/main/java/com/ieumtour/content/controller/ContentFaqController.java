package com.ieumtour.content.controller;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.content.dto.FaqResponse;
import com.ieumtour.content.service.ContentFaqService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ContentFaqController {

    private final ContentFaqService faqService;

    /** 고객 FAQ(C-31)의 공개 목록을 반환한다. */
    @GetMapping("/api/faqs")
    public ApiResponse<List<FaqResponse>> getFaqs() {
        return ApiResponse.ok(faqService.getPublicFaqs());
    }
}
