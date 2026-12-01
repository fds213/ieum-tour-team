package com.ieumtour.common.util;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

/**
 * 한국 시간. 서버의 날짜·시각 규칙(docs/api/README.md 3.4)을 한곳에 둔다.
 *
 * <ul>
 *   <li>"오늘"은 한국 날짜다 — {@code LocalDate.now(clock)}. 시계({@link java.time.Clock})는 한국 시간대로 만든다
 *       ({@code ClockConfig}).
 *   <li>DB의 일시({@code timestamptz})는 시간대 없이 한 순간({@link Instant})으로 읽는다. 응답에 넣을 때는
 *       {@link #toApi(Instant)}로 {@code +09:00}을 붙인다 → {@code "2026-12-24T09:30:00+09:00"}.
 * </ul>
 */
public final class KoreaTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Seoul");

    /** 한국은 일광절약시간이 없어 언제나 +09:00이다. */
    public static final ZoneOffset OFFSET = ZoneOffset.ofHours(9);

    private KoreaTime() {}

    /** 응답에 넣을 일시. 초 아래는 버린다(화면은 분까지만 보인다). {@code null}이면 {@code null}. */
    public static OffsetDateTime toApi(Instant instant) {
        return instant == null ? null : instant.atOffset(OFFSET).truncatedTo(ChronoUnit.SECONDS);
    }
}
