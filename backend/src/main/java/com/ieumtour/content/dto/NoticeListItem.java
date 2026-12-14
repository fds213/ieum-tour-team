package com.ieumtour.content.dto;

import com.ieumtour.common.util.KoreaTime;
import java.time.Instant;
import java.time.OffsetDateTime;

/** 고객 공지 목록의 한 줄. */
public record NoticeListItem(Long id, String title, boolean pinned, OffsetDateTime createdAt) {

    /** 공지 목록 JPQL에서 읽은 등록 시각을 API 시간대로 바꾼다. */
    public NoticeListItem(Long id, String title, boolean pinned, Instant createdAt) {
        this(id, title, pinned, KoreaTime.toApi(createdAt));
    }
}
