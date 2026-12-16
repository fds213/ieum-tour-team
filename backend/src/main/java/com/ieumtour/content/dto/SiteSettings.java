package com.ieumtour.content.dto;

import java.util.List;

/** 고객에게 공개하는 사이트 설정. */
public record SiteSettings(
        String companyName,
        String ceoName,
        String businessNo,
        String tourismBusinessNo,
        String mailOrderBusinessNo,
        String guaranteeInsurance,
        String address,
        String phone,
        String email,
        String businessHours,
        String lunchHours,
        String logoUrl,
        BankAccount bankAccount,
        String kakaoChannelUrl,
        String companyIntroHtml,
        String cityTourUrl,
        boolean lodgingMenuEnabled,
        boolean passMenuEnabled,
        List<RelatedLink> relatedLinks,
        List<SnsLink> snsLinks) {

    public record BankAccount(String bankName, String accountNo, String accountHolder) {}

    public record RelatedLink(String name, String url) {}

    public record SnsLink(SnsType type, String url) {}

    public enum SnsType {
        INSTAGRAM,
        FACEBOOK,
        THREADS,
        YOUTUBE,
        BLOG
    }
}
