package com.ieumtour.common.exception;

import lombok.Getter;

/**
 * 업무 규칙에 어긋났을 때 서비스에서 던지는 예외. 컨트롤러에서 try-catch 하지 않는다.
 * {@link GlobalExceptionHandler}가 받아서 {@link ErrorCode}의 상태 코드와 공통 응답 형식으로 바꾼다.
 *
 * <pre>
 * throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
 * throw new BusinessException(ReservationErrorCode.RESERVATION_SEAT_FULL, "남은 자리가 2석입니다.");
 * </pre>
 *
 * <p>두 번째 형태의 문장도 사용자에게 그대로 보이므로 내부 정보를 넣지 않는다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    /** 오류 코드의 기본 문장으로 만든다. */
    public BusinessException(ErrorCode errorCode) {
        super(errorCode.message());
        this.errorCode = errorCode;
    }

    /** 기본 문장 대신 이 문장을 사용자에게 보인다. */
    public BusinessException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
