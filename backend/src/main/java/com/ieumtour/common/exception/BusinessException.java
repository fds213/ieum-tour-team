package com.ieumtour.common.exception;

import com.ieumtour.common.response.ApiResponse.FieldErrorDetail;
import java.util.List;
import lombok.Getter;

/**
 * 업무 규칙에 어긋났을 때 서비스에서 던지는 예외. 컨트롤러에서 try-catch 하지 않는다.
 * {@link GlobalExceptionHandler}가 받아서 {@link ErrorCode}의 상태 코드와 공통 응답 형식으로 바꾼다.
 *
 * <pre>
 * throw new BusinessException(ProductErrorCode.PRODUCT_NOT_FOUND);
 * throw new BusinessException(ReservationErrorCode.RESERVATION_SEAT_FULL, "남은 자리가 2석입니다.");
 * throw BusinessException.invalidField("newPassword", "아이디와 다른 비밀번호를 입력해 주세요.");
 * </pre>
 *
 * <p>두 번째·세 번째 형태의 문장도 사용자에게 그대로 보이므로 내부 정보를 넣지 않는다.
 */
@Getter
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    /** 입력값이 틀린 칸과 이유. 응답의 {@code error.fieldErrors}가 된다. 없으면 빈 목록. */
    private final List<FieldErrorDetail> fieldErrors;

    /** 오류 코드의 기본 문장으로 만든다. */
    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.message(), List.of());
    }

    /** 기본 문장 대신 이 문장을 사용자에게 보인다. */
    public BusinessException(ErrorCode errorCode, String message) {
        this(errorCode, message, List.of());
    }

    /** 문장과 칸별 이유를 함께 담는다. */
    private BusinessException(ErrorCode errorCode, String message, List<FieldErrorDetail> fieldErrors) {
        super(message);
        this.errorCode = errorCode;
        this.fieldErrors = List.copyOf(fieldErrors);
    }

    /**
     * 칸 하나가 틀렸다(400 INVALID_INPUT). {@code @Valid}로 볼 수 없는 규칙 — 저장된 값과 견줘야 하는 규칙 등 — 을 서비스에서 볼 때
     * 쓴다. 응답 모양은 {@code @Valid} 실패와 같다.
     */
    public static BusinessException invalidField(String field, String reason) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return new BusinessException(errorCode, errorCode.message(), List.of(new FieldErrorDetail(field, reason)));
    }
}
