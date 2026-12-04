package com.ieumtour.member.service;

import com.ieumtour.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 관리자 계정 영역의 오류. 명세: docs/api/member.md 각 API의 「오류」. 로그인·권한 오류 넷(UNAUTHORIZED·LOGIN_FAILED·FORBIDDEN·
 * ADMIN_PASSWORD_CHANGE_REQUIRED)은 모든 영역이 같이 써서 {@code CommonErrorCode}에 있다.
 */
public enum MemberErrorCode implements ErrorCode {
    /** 비밀번호 바꾸기에서 지금 비밀번호가 틀렸거나 계정이 잠겼다 — 둘을 가르지 않는다(member.md 1.3, A-01 비밀번호 바꾸기). */
    ADMIN_CURRENT_PASSWORD_MISMATCH(
            HttpStatus.BAD_REQUEST,
            "지금 비밀번호가 맞지 않습니다. 로그인과 합쳐 5번 틀리면 10분 동안 로그인과 비밀번호 바꾸기를 할 수 없습니다."),
    /** 같은 계정의 다른 요청이 계정 행을 잡고 있어 3초 안에 차례가 오지 않았다. 아무것도 바꾸지 않았다(member.md 1.3). */
    ADMIN_USER_BUSY(HttpStatus.CONFLICT, "같은 계정의 다른 요청을 처리하고 있습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    MemberErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    /** 응답의 HTTP 상태 코드. */
    @Override
    public HttpStatus status() {
        return status;
    }

    /** 응답의 {@code error.code} — enum 이름 그대로. */
    @Override
    public String code() {
        return name();
    }

    /** 응답의 {@code error.message}. */
    @Override
    public String message() {
        return message;
    }
}
