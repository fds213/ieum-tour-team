package com.ieumtour.content.dto;

/** 고객 회사 소개 화면에 표시할 연혁 한 건. 월을 특정하지 않으면 month는 null이다. */
public record CompanyHistoryResponse(long id, int year, Integer month, String content) {}
