package com.ieumtour.member.dto;

/**
 * 계정 추가·비밀번호 초기화의 응답 (member.md A-47). 임시 비밀번호는 이 응답에만 온다(1.4).
 *
 * <p>{@code toString}은 임시 비밀번호를 내보내지 않는다(로그에 남지 않게).
 */
public record AdminUserTemporaryPassword(long id, String loginId, String temporaryPassword) {

    /** 임시 비밀번호를 가린다. */
    @Override
    public String toString() {
        return "AdminUserTemporaryPassword[id=" + id + ", loginId=" + loginId + ", temporaryPassword=****]";
    }
}
