package com.ieumtour.member.service;

import com.ieumtour.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 회원·관리자 계정 영역의 오류. 명세: docs/api/member.md 각 API의 「오류」. 로그인·권한 오류 넷(UNAUTHORIZED·LOGIN_FAILED·FORBIDDEN·
 * ADMIN_PASSWORD_CHANGE_REQUIRED)은 모든 영역이 같이 써서 {@code CommonErrorCode}에 있다.
 */
public enum MemberErrorCode implements ErrorCode {
    MEMBER_SIGNUP_EXPIRED(HttpStatus.CONFLICT, "가입 대기가 끝났습니다. 소셜 로그인을 다시 시작해 주세요."),
    MEMBER_ALREADY_REGISTERED(HttpStatus.CONFLICT, "이미 가입한 계정입니다. 다시 로그인해 주세요."),
    /** 비밀번호 바꾸기에서 지금 비밀번호가 틀렸거나 계정이 잠겼다 — 둘을 가르지 않는다(member.md 1.3, A-01 비밀번호 바꾸기). */
    ADMIN_CURRENT_PASSWORD_MISMATCH(
            HttpStatus.BAD_REQUEST,
            "지금 비밀번호가 맞지 않습니다. 로그인과 합쳐 5번 틀리면 10분 동안 로그인과 비밀번호 바꾸기를 할 수 없습니다."),
    /**
     * 같은 계정의 다른 요청이 계정 행을 잡고 있어 3초 안에 차례가 오지 않았다. 아무것도 바꾸지 않았다(member.md 1.3) — 비밀번호 바꾸기와
     * 계정 관리(A-47)의 쓰기.
     */
    ADMIN_USER_BUSY(HttpStatus.CONFLICT, "같은 계정의 다른 요청을 처리하고 있습니다. 잠시 후 다시 시도해 주세요."),
    /** 없는 계정이다(A-47 비밀번호 초기화·사용 중지). */
    ADMIN_USER_NOT_FOUND(HttpStatus.NOT_FOUND, "관리자 계정을 찾을 수 없습니다. 목록을 다시 불러와 주세요."),
    /** 계정 관리로 자기 계정을 바꾸려 했다(A-47). 자기 비밀번호는 비밀번호 바꾸기로 바꾼다. */
    ADMIN_USER_SELF_CHANGE(
            HttpStatus.CONFLICT, "자기 계정은 여기서 바꿀 수 없습니다. 자기 비밀번호는 「비밀번호 바꾸기」로 바꿔 주세요."),
    /**
     * 사용 중지하면 사용 중인 SUPER가 남지 않는다 — 다른 관리자가 같은 때에 계정을 바꿨다(A-47 사용 중지). 두 관리자가 서로를
     * 사용 중지하면 뒤 요청이 이것이다.
     */
    ADMIN_USER_LAST_ACTIVE(
            HttpStatus.CONFLICT, "다른 관리자가 같은 때에 계정을 바꿔 사용 중지하지 않았습니다. 목록을 다시 불러와 확인해 주세요."),
    /** 이미 있는 아이디다 — 사용 중지된 계정의 아이디도 다시 쓰지 않는다(A-47 계정 추가). */
    ADMIN_USER_LOGIN_ID_DUPLICATE(
            HttpStatus.CONFLICT, "이미 있는 아이디입니다. 사용 중지된 계정의 아이디도 다시 쓸 수 없습니다.");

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
