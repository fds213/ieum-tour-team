package com.ieumtour.content.dto;

import com.ieumtour.common.util.KoreaTime;
import java.time.Instant;
import java.time.OffsetDateTime;

/** 관리자 공지 목록의 한 줄. */
public record AdminNoticeListItem(Long id, String title, boolean pinned, boolean visible, OffsetDateTime createdAt) {

    /** 공지 목록 JPQL에서 읽은 등록 시각을 API 시간대로 바꾼다. */
    public AdminNoticeListItem(Long id, String title, boolean pinned, boolean visible, Instant createdAt) {
        this(id, title, pinned, visible, KoreaTime.toApi(createdAt));
    }
}
