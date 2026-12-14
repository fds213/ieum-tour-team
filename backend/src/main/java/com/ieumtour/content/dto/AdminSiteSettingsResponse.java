package com.ieumtour.content.dto;

import java.util.List;

/** 관리자 사이트 설정(A-49). 회사 소개와 시티투어 주소는 다른 화면의 값이다. */
public record AdminSiteSettingsResponse(
        String companyName, String ceoName, String businessNo, String tourismBusinessNo,
        String mailOrderBusinessNo, String guaranteeInsurance, String address,
        String phone, String email, String businessHours, String lunchHours,
        String logoUrl, SiteSettings.BankAccount bankAccount, String kakaoChannelUrl,
        List<SiteSettings.RelatedLink> relatedLinks, List<SiteSettings.SnsLink> snsLinks,
        int unpaidReleaseDays, boolean infantOccupiesSeat, Long domesticFullPaymentLimitAmount, long version) {}
