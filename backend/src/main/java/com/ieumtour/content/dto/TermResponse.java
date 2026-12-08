package com.ieumtour.content.dto;

import com.ieumtour.common.util.KoreaTime;
import com.ieumtour.content.entity.Term;
import com.ieumtour.content.entity.TermType;
import java.time.OffsetDateTime;

/** 고객에게 공개하는 약관 판과 종류별 동의·표시 정보. */
public record TermResponse(
        long id,
        TermType termsType,
        String title,
        String version,
        OffsetDateTime effectiveAt,
        String contentHtml,
        boolean required,
        boolean agreeAtBooking,
        TermType.AppliesTo appliesTo,
        boolean listed) {

    /** 약관 판에 종류별 동의·표시 정보를 붙여 고객 응답으로 바꾼다. */
    public static TermResponse from(Term term) {
        TermType type = term.getTermsType();
        return new TermResponse(
                term.getId(), type, term.getTitle(), term.getVersion(), KoreaTime.toApi(term.getEffectiveAt()),
                term.getContentHtml(), type.isRequired(), type.isAgreeAtBooking(), type.getAppliesTo(), type.isListed());
    }
}
