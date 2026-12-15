package com.ieumtour.content.service;

import static org.springframework.http.HttpStatus.NOT_FOUND;

import com.ieumtour.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
public enum ContentErrorCode implements ErrorCode {
    SITE_SETTINGS_CHANGED(HttpStatus.CONFLICT, "설정이 바뀌어 저장하지 못했습니다. 입력값을 따로 적어 두고 새로고침한 뒤 다시 확인해 주세요."),
    NOTICE_NOT_FOUND(NOT_FOUND, "공지를 찾을 수 없습니다."),
    FAQ_NOT_FOUND(NOT_FOUND, "그사이 다른 관리자가 지운 질문입니다."),
    FAQ_CHANGED(HttpStatus.CONFLICT, "그사이 다른 관리자가 이 질문을 고쳤습니다.");

    private final HttpStatus status;
    private final String message;

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }
}
