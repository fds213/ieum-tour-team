package com.ieumtour.content.dto;

import java.time.OffsetDateTime;

/** 관리자 공지 상세. */
public record AdminNoticeDetail(
        Long id, String title, boolean pinned, boolean visible, OffsetDateTime createdAt, String contentHtml) {}
