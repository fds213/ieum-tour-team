package com.ieumtour.common.exception;

import com.ieumtour.common.response.ApiResponse;
import com.ieumtour.common.response.ApiResponse.FieldErrorDetail;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 컨트롤러·서비스 어디서 예외가 나든 여기서 받아 {@link ApiResponse} 실패 모양으로 바꾼다.
 *
 * <p>Legacy에서 컨트롤러마다 try-catch 하던 일을 한곳에 모은 것이다. 처리 순서:
 *
 * <ol>
 *   <li>{@link BusinessException}: 서비스가 일부러 던진 업무 예외 → 그 {@link ErrorCode}의 상태 코드와 문장
 *   <li>입력값 검사 실패({@code @Valid}) → 400, 어느 칸이 왜 틀렸는지 {@code fieldErrors}에 담는다
 *   <li>그 밖에 Spring이 아는 요청 오류(잘못된 JSON, 없는 주소, 지원하지 않는 방식 …) → Spring이 정한 상태 코드,
 *       문장은 {@link CommonErrorCode}
 *   <li>예상하지 못한 오류 → 500. 내부 내용은 로그에만 남기고 화면에는 일반 문장만 보낸다
 * </ol>
 *
 * <p>Spring Security 필터에서 나는 오류(로그인 필요 401, 권한 없음 403)는 컨트롤러에 닿기 전이라 여기로 오지 않는다.
 * {@code SecurityConfig}가 같은 모양으로 쓴다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    /** 서비스가 던진 업무 예외를 그 오류 코드의 상태와 문장(칸별 이유가 있으면 그것도)으로 바꾼다. */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiResponse<Void>> handleBusinessException(BusinessException e) {
        ErrorCode errorCode = e.getErrorCode();
        log.info("업무 예외 {}: {}", errorCode.code(), e.getMessage());
        return ResponseEntity.status(errorCode.status())
                .body(ApiResponse.fail(errorCode.code(), e.getMessage(), e.getFieldErrors()));
    }

    /** 요청 본문(JSON) 검사 실패: {@code @Valid @RequestBody}. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDetail> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();
        return invalidInput(fieldErrors, headers, status);
    }

    /**
     * 주소·쿼리·헤더 값의 검사 오류에는 어노테이션에 지정한 이름을 쓰고, 생략하면 자바 파라미터 이름을 쓴다.
     *
     * <p>주소·쿼리·헤더 값에 검사가 붙은 메서드는 {@code @Valid @RequestBody} 본문
     * 검사 실패도 이 예외로 함께 온다(Spring 6.1부터). 본문처럼 칸이 있는 값({@link ParameterErrors})은 본문의 칸 이름
     * ({@code minPax}, {@code prices[0].price})으로, 본문 객체 전체에 걸린 오류는 자바 파라미터 이름
     * ({@code request})으로 담는다(이슈 #188).
     */
    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(
            HandlerMethodValidationException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<FieldErrorDetail> fieldErrors = ex.getParameterValidationResults().stream()
                .flatMap(result -> {
                    MethodParameter parameter = result.getMethodParameter();
                    if (result instanceof ParameterErrors errors) {
                        String prefix = elementPrefix(result);
                        return errors.getAllErrors().stream()
                                .map(error -> new FieldErrorDetail(
                                        error instanceof FieldError fieldError
                                                ? prefix + fieldError.getField()
                                                : requestFieldName(parameter),
                                        error.getDefaultMessage()));
                    }
                    String fieldName = requestFieldName(parameter);
                    return result.getResolvableErrors().stream()
                            .map(error -> new FieldErrorDetail(fieldName, error.getDefaultMessage()));
                })
                .toList();
        return invalidInput(fieldErrors, headers, status);
    }

    /** 주소·쿼리·헤더에 명시한 이름을 찾고, 없으면 자바 파라미터 이름을 돌려준다. */
    private String requestFieldName(MethodParameter parameter) {
        PathVariable path = parameter.getParameterAnnotation(PathVariable.class);
        if (path != null) {
            return requestFieldName(path.name(), path.value(), parameter);
        }
        RequestParam query = parameter.getParameterAnnotation(RequestParam.class);
        if (query != null) {
            return requestFieldName(query.name(), query.value(), parameter);
        }
        RequestHeader header = parameter.getParameterAnnotation(RequestHeader.class);
        if (header != null) {
            return requestFieldName(header.name(), header.value(), parameter);
        }
        return parameter.getParameterName();
    }

    /** 어노테이션의 name, value 순으로 확인하고, 둘 다 비면 자바 파라미터 이름을 쓴다. */
    private String requestFieldName(String name, String value, MethodParameter parameter) {
        if (!name.isEmpty()) {
            return name;
        }
        return value.isEmpty() ? parameter.getParameterName() : value;
    }

    /** 본문이 목록 그 자체({@code List<항목>})면 칸 이름 앞에 몇 번째 항목인지({@code [1].})를 붙인다. */
    private String elementPrefix(ParameterValidationResult result) {
        Integer index = result.getContainerIndex();
        Object key = result.getContainerKey();
        if (index != null) {
            return "[" + index + "].";
        }
        return key != null ? "[" + key + "]." : "";
    }

    /** 위에서 따로 다루지 않은 Spring MVC 오류는 모두 여기를 거친다. 모양만 공통 형식으로 바꾼다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        if (isResponseCommitted(request)) {
            return null;
        }
        if (statusCode.is5xxServerError()) {
            log.error("요청 처리 중 서버 오류", ex);
        }
        CommonErrorCode errorCode = CommonErrorCode.from(statusCode);
        return ResponseEntity.status(statusCode)
                .headers(headers)
                .body(ApiResponse.fail(errorCode.code(), errorCode.message()));
    }

    /** 예상하지 못한 예외는 500. 내부 내용은 로그에만 남긴다. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleUnexpectedException(Exception e) {
        log.error("처리하지 못한 예외", e);
        CommonErrorCode errorCode = CommonErrorCode.INTERNAL_ERROR;
        return ResponseEntity.status(errorCode.status()).body(ApiResponse.fail(errorCode.code(), errorCode.message()));
    }

    /** 400 INVALID_INPUT 응답에 칸별 이유를 담는다. */
    private ResponseEntity<Object> invalidInput(
            List<FieldErrorDetail> fieldErrors, HttpHeaders headers, HttpStatusCode status) {
        CommonErrorCode errorCode = CommonErrorCode.INVALID_INPUT;
        return ResponseEntity.status(status)
                .headers(headers)
                .body(ApiResponse.fail(errorCode.code(), errorCode.message(), fieldErrors));
    }

    /** 응답을 이미 보내기 시작했으면 본문을 더 쓸 수 없다. */
    private boolean isResponseCommitted(WebRequest request) {
        if (request instanceof ServletWebRequest servletWebRequest) {
            HttpServletResponse response = servletWebRequest.getResponse();
            return response != null && response.isCommitted();
        }
        return false;
    }
}
