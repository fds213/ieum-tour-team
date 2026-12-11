package com.ieumtour.content.dto;

/** 고객 FAQ 화면이 사용하는 질문과 답변. */
public record FaqResponse(long id, String category, String question, String answerHtml) {}
