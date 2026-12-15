package com.ieumtour.content.dto;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.entity.Faq;
import java.time.OffsetDateTime;

/** 관리자 FAQ 목록과 저장 응답(A-41). */
public record AdminFaq(
        long id, String category, String question, String answerHtml, boolean visible, OffsetDateTime updatedAt) {

    /** 저장된 FAQ를 관리자 응답 모양으로 바꾼다. */
    public static AdminFaq from(Faq faq) {
        return new AdminFaq(faq.getId(), faq.getCategory(), faq.getQuestion(), faq.getAnswerHtml(), faq.isVisible(),
                KoreaTime.toApi(faq.getUpdatedAt()));
    }
}
