package com.ieumtour.product.service;

import com.ieumtour.common.exception.ErrorCode;
import org.springframework.http.HttpStatus;

/** 상품 영역의 오류. 명세: docs/api/product.md 각 API의 「오류」. */
public enum ProductErrorCode implements ErrorCode {
    /** 없거나 고객에게 보이지 않는 상품(판매중지·숨김 등) — 화면은 "판매가 끝났거나 없는 상품" 화면을 보인다 */
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "판매가 끝났거나 없는 상품입니다."),

    /** 주소의 상품에 속하지 않거나 이미 지운 사진. */
    PRODUCT_IMAGE_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 사진이 없습니다. 다시 불러와 주세요."),

    /** 편집을 시작한 뒤 바뀐 사진 목록. */
    PRODUCT_IMAGES_CHANGED(HttpStatus.CONFLICT, "사진이 바뀌었습니다. 다시 불러와 주세요."),

    /** 이미 사용 중인 상품코드. */
    PRODUCT_CODE_DUPLICATE(HttpStatus.CONFLICT, "이미 등록된 상품코드입니다."),

    /** 버려졌거나 없는 상품 임시저장. */
    PRODUCT_DRAFT_NOT_FOUND(HttpStatus.NOT_FOUND, "상품 임시저장이 없습니다. 목록을 다시 불러와 주세요."),

    /** 이미 상품이 연결된 임시저장은 쓰기를 할 수 없다. */
    PRODUCT_DRAFT_REGISTERED(HttpStatus.CONFLICT, "이미 상품을 등록한 임시저장입니다."),

    /** 현재 판매상태에서 요청한 기본정보 수정을 저장할 수 없다. */
    PRODUCT_INVALID_STATUS(HttpStatus.CONFLICT, "현재 판매상태에서 요청한 수정을 저장할 수 없습니다."),

    /** 고치거나 지울 카테고리가 없다(다른 관리자가 먼저 지웠을 수 있다) */
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리가 없습니다. 나무를 다시 불러와 주세요."),

    /** 하위 카테고리나 상품(판매상태·노출과 상관없이)이 달려 있어 지울 수 없다 */
    CATEGORY_IN_USE(HttpStatus.CONFLICT, "하위 카테고리나 상품이 있어 지울 수 없습니다. 숨기기를 쓰세요."),

    /** 선택한 번호의 출발건이 없다 */
    DEPARTURE_NOT_FOUND(HttpStatus.NOT_FOUND, "신청할 수 없는 출발일입니다."),

    /** 남은 자리 < 신청 인원 */
    DEPARTURE_FULL(HttpStatus.CONFLICT, "남은 자리보다 많은 인원입니다. 인원을 줄이거나 다른 출발일을 골라 주세요."),

    /** 예약받는 상태가 아니거나, 마감일시가 지났거나, 남은 자리가 0이다 */
    DEPARTURE_NOT_BOOKABLE(HttpStatus.CONFLICT, "마감되었거나 신청할 수 없는 출발일입니다. 다른 출발일을 골라 주세요."),

    /** 지금 상태가 fromStatus와 다르거나(다른 관리자가 먼저 바꿈), 그 방향으로 갈 수 없거나, 출발일이 지났다 */
    DEPARTURE_INVALID_STATUS(HttpStatus.CONFLICT, "상태를 바꿀 수 없습니다. 목록을 다시 불러와 지금 상태를 확인해 주세요."),

    /** 행사취소했거나 출발일이 지난 출발건은 고칠 수 없고, 출발 당일에는 날짜를 바꿀 수 없다 */
    DEPARTURE_NOT_EDITABLE(HttpStatus.CONFLICT, "행사취소했거나 출발일이 지난 출발건은 고칠 수 없고, 출발 당일에는 출발일·귀국일을 바꿀 수 없습니다."),

    /** 정원을 줄였는데 이미 받은 예약 인원보다 작다 */
    DEPARTURE_MAX_PAX_TOO_SMALL(HttpStatus.CONFLICT, "최대 인원을 지금 예약 인원보다 적게 줄일 수 없습니다."),

    /** 같은 일괄 등록 요청 키로 처음과 다른 내용을 보냈다(A-22). 처음 제출이 이미 저장됐을 수 있다. */
    DEPARTURE_BULK_REQUEST_MISMATCH(HttpStatus.CONFLICT,
            "처음 등록이 이미 저장됐을 수 있습니다. 출발일 목록에서 먼저 확인한 뒤 미리 보기를 다시 만들어 주세요.");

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
