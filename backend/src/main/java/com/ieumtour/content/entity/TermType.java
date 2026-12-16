package com.ieumtour.content.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 약관 종류별 동의·표시 규칙. 선언 순서가 content.md의 응답 순서다. */
@Getter
@RequiredArgsConstructor
public enum TermType {
    SERVICE(true, true, AppliesTo.ALL, true),
    OVERSEAS_TRAVEL(true, true, AppliesTo.OVERSEAS, true),
    DOMESTIC_TRAVEL(true, true, AppliesTo.DOMESTIC, true),
    DISPUTE_RESOLUTION(false, false, AppliesTo.ALL, true),
    PRIVACY_POLICY(false, false, AppliesTo.ALL, true),
    PRIVACY_CONSENT(true, true, AppliesTo.ALL, false),
    MARKETING(false, true, AppliesTo.ALL, false),
    SIGNUP_PRIVACY_CONSENT(false, false, AppliesTo.ALL, false);

    private final boolean required;
    private final boolean agreeAtBooking;
    private final AppliesTo appliesTo;
    private final boolean listed;

    public enum AppliesTo {
        ALL,
        DOMESTIC,
        OVERSEAS
    }
}
