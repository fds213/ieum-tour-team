package com.ieumtour.member.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "member_social_account")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberSocialAccount {
    public enum Provider { GOOGLE, KAKAO, NAVER }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "member_id")
    private Long memberId;
    @Enumerated(EnumType.STRING)
    @Column(name = "provider")
    private Provider provider;
    @Column(name = "provider_user_id")
    private String providerUserId;
}
