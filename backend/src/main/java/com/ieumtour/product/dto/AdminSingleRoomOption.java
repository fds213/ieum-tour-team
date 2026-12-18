package com.ieumtour.product.dto;

/** A-15 관리자 옵션 조회·저장 응답. 고객 응답과 달리 숨김 여부를 포함한다. */
public record AdminSingleRoomOption(long optionId, String name, long price, boolean visible) {}
