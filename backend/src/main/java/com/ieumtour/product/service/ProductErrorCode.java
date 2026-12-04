package com.ieumtour.product.service;

import com.ieumtour.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** 상품 영역의 오류. 명세: docs/api/product.md 각 API의 「오류」. */
public enum ProductErrorCode implements ErrorCode {
    /** 없거나 고객에게 보이지 않는 상품(판매중지·숨김 등) — 화면은 "판매가 끝났거나 없는 상품" 화면을 보인다 */
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "판매가 끝났거나 없는 상품입니다."),
    /** 이미 사용 중인 상품코드. */
    PRODUCT_CODE_DUPLICATE(HttpStatus.CONFLICT, "이미 등록된 상품코드입니다."),
    /** 현재 판매상태에서 요청한 기본정보 수정을 저장할 수 없다. */
    PRODUCT_INVALID_STATUS(HttpStatus.CONFLICT, "현재 판매상태에서 요청한 수정을 저장할 수 없습니다.");

    private final HttpStatus status;
    private final String message;

    ProductErrorCode(HttpStatus status, String message) {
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
