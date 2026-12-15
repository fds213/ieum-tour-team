package com.ieumtour.reservation.entity;

/** 환불 기록의 처리 상태. 대기는 이체 전, 완료는 이체를 마치고 기록한 뒤다. */
public enum RefundStatus {
    PENDING, DONE
}
