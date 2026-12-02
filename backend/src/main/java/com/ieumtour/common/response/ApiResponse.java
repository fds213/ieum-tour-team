package com.ieumtour.common.response;

import java.util.List;

/**
 * 서버가 화면에 보내는 모든 응답의 공통 모양.
 *
 * <pre>
 * 성공: { "success": true,  "data": { ... }, "error": null }
 * 실패: { "success": false, "data": null,    "error": { "code": "...", "message": "...", "fieldErrors": [] } }
 * </pre>
 *
 * <ul>
 *   <li>HTTP 상태 코드(200, 400, 404 …)도 그대로 쓴다. 화면은 상태 코드로 성공·실패를 먼저 가르고,
 *       실패면 {@code error.code}로 무슨 실패인지 구분한다.
 *   <li>{@code error.message}는 고객·관리자에게 그대로 보여 줄 수 있는 문장이다. 내부 정보(SQL, 스택 등)를 넣지 않는다.
 *   <li>{@code error.fieldErrors}는 입력값 검사에 실패한 칸 목록이다. 없으면 빈 목록.
 * </ul>
 *
 * <p>컨트롤러는 {@code ApiResponse.ok(데이터)}를 돌려주기만 하면 된다. 실패 응답은
 * {@link com.ieumtour.common.exception.GlobalExceptionHandler}가 만든다.
 */
public record ApiResponse<T>(boolean success, T data, ErrorBody error) {

    /** 데이터를 담은 성공 응답. */
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null);
    }

    /** 돌려줄 데이터가 없는 성공 응답 (예: 삭제·상태 변경·로그인). */
    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(true, null, null);
    }

    /** 칸별 오류가 없는 실패 응답. */
    public static ApiResponse<Void> fail(String code, String message) {
        return fail(code, message, List.of());
    }

    /** 칸별 오류를 담은 실패 응답. */
    public static ApiResponse<Void> fail(String code, String message, List<FieldErrorDetail> fieldErrors) {
        return new ApiResponse<>(false, null, new ErrorBody(code, message, fieldErrors));
    }

    /** 실패 응답의 {@code error} 부분. */
    public record ErrorBody(String code, String message, List<FieldErrorDetail> fieldErrors) {}

    /**
     * 입력값 검사에 실패한 칸 하나.
     *
     * @param field 칸 이름 (예: {@code bookerName})
     * @param reason 사람이 읽을 이유 (예: "비어 있을 수 없습니다")
     */
    public record FieldErrorDetail(String field, String reason) {}
}
