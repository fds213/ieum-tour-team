package com.ieumtour.member.entity;

/** 관리자 계정 상태 {@code admin_user.status} (erd.md 3.21). 잠금은 상태가 아니라 {@code locked_until}로 정한다(member.md 1.3). */
public enum AdminStatus {
    ACTIVE,
    DISABLED
}
