package com.ieumtour.content.service;

import static org.springframework.http.HttpStatus.NOT_FOUND;

import com.ieumtour.common.exception.ErrorCode;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;

@AllArgsConstructor
public enum ContentErrorCode implements ErrorCode {
    NOTICE_NOT_FOUND(NOT_FOUND, "공지를 찾을 수 없습니다.");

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
