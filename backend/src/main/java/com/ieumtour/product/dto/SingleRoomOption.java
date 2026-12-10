package com.ieumtour.product.dto;

/**
 * 지금 고를 수 있는 1인실 옵션 (#141·#95 — 상품마다 하나). C-04 상품 상세와 C-10 신청서용 출발건이 같은 모양으로 쓴다.
 *
 * @param optionId 신청 요청 {@code options[].optionId}에 그대로 보낸다
 * @param price 1명이 전체 일정에서 1인실을 쓰는 추가 요금(원)
 */
public record SingleRoomOption(long optionId, String name, long price) {}
