package com.ieumtour.member.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class PasswordResetLimiter {

    private static final Duration WINDOW = Duration.ofMinutes(10);
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_RECORDS = 10_000;

    private final Clock clock;
    private final Map<String, Attempt> attempts = new HashMap<>();

    private record Attempt(int count, Instant expiresAt) {}

    // 정리된 이메일의 한도 확인과 횟수 증가를 함께 처리한다. 회원 조회 전에 한 번만 부른다.
    public synchronized boolean tryAcquire(String normalizedEmail) {
        Instant now = clock.instant();
        Attempt attempt = attempts.get(normalizedEmail);
        if (attempt != null && now.isBefore(attempt.expiresAt())) {
            if (attempt.count() >= MAX_ATTEMPTS) {
                return false;
            }
            attempts.put(normalizedEmail, new Attempt(attempt.count() + 1, attempt.expiresAt()));
            return true;
        }

        if (attempt == null && attempts.size() >= MAX_RECORDS) {
            removeExpired(now);
            if (attempts.size() >= MAX_RECORDS) {
                return false;
            }
        }
        attempts.put(normalizedEmail, new Attempt(1, now.plus(WINDOW)));
        return true;
    }

    // 요청이 없어도 10분마다 만료된 기록을 지운다.
    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
    synchronized void cleanUp() {
        removeExpired(clock.instant());
    }

    // 첫 요청부터 10분이 지난 기록만 지운다.
    private void removeExpired(Instant now) {
        attempts.values().removeIf(attempt -> !now.isBefore(attempt.expiresAt()));
    }
}
