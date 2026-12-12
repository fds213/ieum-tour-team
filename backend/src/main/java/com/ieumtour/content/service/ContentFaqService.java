package com.ieumtour.content.service;

import com.ieumtour.content.dto.FaqResponse;
import com.ieumtour.content.repository.FaqRepository;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ContentFaqService {

    private final FaqRepository faqRepository;

    /** 고객에게 표시할 질문과 답변을 조회한다. */
    @Transactional(readOnly = true)
    public List<FaqResponse> getPublicFaqs() {
        return faqRepository.findByVisibleTrueOrderByDisplayOrderAscIdAsc();
    }
}
