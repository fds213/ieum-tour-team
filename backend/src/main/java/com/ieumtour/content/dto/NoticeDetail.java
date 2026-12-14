package com.ieumtour.content.dto;

import java.time.OffsetDateTime;

/** 고객 공지 상세. */
public record NoticeDetail(Long id, String title, boolean pinned, OffsetDateTime createdAt, String contentHtml) {}
