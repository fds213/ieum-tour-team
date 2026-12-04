package com.ieumtour.member.entity;

/** 관리자 역할 {@code admin_user.role} (erd.md 3.21). MVP는 모두 SUPER이고, SUPER가 아니면 로그인하지 않는다(member.md 1.2). */
public enum AdminRole {
    SUPER,
    PRODUCT,
    RESERVATION
}
