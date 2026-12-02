package com.ieumtour.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 오류 코드의 약속. 영역마다 이 인터페이스를 구현한 enum을 하나씩 만든다(예: {@code ProductErrorCode}).
 *
 * <ul>
 *   <li>{@link #code()}는 화면이 오류를 구분하는 값이다. 영역 이름을 앞에 붙여 겹치지 않게 한다
 *       (예: {@code PRODUCT_NOT_FOUND}, {@code RESERVATION_SEAT_FULL}). 이름은 그 영역의 API 명세에 적는다.
 *   <li>{@link #message()}는 사용자에게 보여 줄 기본 문장이다.
 * </ul>
 */
public interface ErrorCode {

    /** 응답의 HTTP 상태 코드. */
    HttpStatus status();

    /** 응답의 {@code error.code}. */
    String code();

    /** 응답의 {@code error.message} 기본 문장. */
    String message();
}
