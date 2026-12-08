package com.ieumtour.common.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/**
 * 특정 영역에 속하지 않는 공통 오류.
 *
 * <p>로그인·권한 오류 넷(UNAUTHORIZED·LOGIN_FAILED·FORBIDDEN·ADMIN_PASSWORD_CHANGE_REQUIRED)은 모든 영역이 같이 쓴다
 * (docs/api/README.md 3.3, 규칙은 docs/api/member.md 1장).
 */
public enum CommonErrorCode implements ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값을 확인해 주세요."),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 맞지 않습니다. 5번 틀리면 10분 동안 로그인할 수 없습니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "권한이 없습니다."),
    ADMIN_PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN, "임시 비밀번호를 바꾼 뒤에 쓸 수 있습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 주소를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    UNSUPPORTED_REQUEST(HttpStatus.BAD_REQUEST, "처리할 수 없는 요청입니다."),
    INVALID_IMAGE(HttpStatus.BAD_REQUEST, "JPEG·PNG·WebP 그림만 올릴 수 있습니다."),
    FILE_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "파일이 너무 큽니다. 그림은 한 장에 10MB, 한 번에 50MB까지 올릴 수 있습니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.");

    private final HttpStatus status;
    private final String message;

    CommonErrorCode(HttpStatus status, String message) {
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

    /** Spring이 정한 HTTP 상태 코드에 맞는 공통 오류를 고른다. */
    public static CommonErrorCode from(HttpStatusCode statusCode) {
        return switch (statusCode.value()) {
            case 400 -> INVALID_INPUT;
            case 404 -> NOT_FOUND;
            case 405 -> METHOD_NOT_ALLOWED;
            // 올린 파일이 application.yml 의 spring.servlet.multipart 크기를 넘었다
            case 413 -> FILE_TOO_LARGE;
            default -> statusCode.is5xxServerError() ? INTERNAL_ERROR : UNSUPPORTED_REQUEST;
        };
    }
}
