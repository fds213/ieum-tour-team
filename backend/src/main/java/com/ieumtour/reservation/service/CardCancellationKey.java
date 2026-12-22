package com.ieumtour.reservation.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

final class CardCancellationKey {

    /** 취소 사유는 고정하고, DB에 남긴 기준 시각이 바뀔 때만 다른 키를 만든다. */
    static UUID of(UUID requestId, Instant requestedAt) {
        String value = requestId + ":" + requestedAt.truncatedTo(ChronoUnit.MICROS);
        return UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8));
    }
}
