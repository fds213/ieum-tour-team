package com.ieumtour.reservation.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Component
@RequiredArgsConstructor
public class ReservationAccessStore {

    private static final SecureRandom RANDOM = new SecureRandom();
    // 실패 기록 보관 기간. [가정] docs/erd.md 3.14
    private static final Duration ATTEMPT_KEEP = Duration.ofDays(1);

    private final Clock clock;
    private final ConcurrentHashMap<String, TokenEntry> tokens = new ConcurrentHashMap<>();
    // 예약번호 → 실패 기록 (최근 실패 순으로 유지, synchronized 안에서만 접근)
    private final Map<String, Attempt> attempts = new LinkedHashMap<>();
    // 예약번호 → 현재 휴대폰 확인이 진행 중인 동시 시도 수 (synchronized 안에서만 접근)
    private final Map<String, Integer> inFlight = new HashMap<>();


    //조회 확인 토큰의 유효 시간. [가정] docs/api/reservation.md 1.2
    private static final Duration ACCESS_TTL = Duration.ofMinutes(30);
    // 연속 실패 허용 횟수. [가정] docs/erd.md 3.14
    private static final int MAX_FAILURES = 5;
    // 잠금 시간. [가정] docs/erd.md 3.14
    private static final Duration LOCK_TIME = Duration.ofMinutes(10);
    // 실패 기록 상한. 없는 번호로 계속 보내도 메모리가 넘치지 않게 한다
    private static final int MAX_ATTEMPT_RECORDS = 10_000;


    private record TokenEntry(long reservationId, Instant expiresAt) { }
    private record Attempt(int failures, Instant lockedUntil, Instant lastFailedAt) { }

    //발급 결과: 손님에게 줄 토큰 원본과 만료 시간.
    public record IssuedToken(String token, Instant expiresAt) { }
    public record LookupResult(LookupStatus status, Long reservationId) { }

    public enum LookupStatus { SUCCESS, FAILED, LIMITED }

    // 예약번호별로 시도 횟수를 세고, 통과한 요청만 폰번 확인. 정리한 예약번호(빈칸 제거·대문자)를 받는다
    public LookupResult lookup(String reservationNo, Supplier<Optional<Long>> phoneCheck) {
        if (!beginLookup(reservationNo)) {
            return new LookupResult(LookupStatus.LIMITED, null);
        }

        Optional<Long> reservationId;
        try {
            reservationId = phoneCheck.get();
        } catch (RuntimeException | Error e) {
            cancelLookup(reservationNo);
            throw e;
        }

        if (reservationId.isPresent()) {
            finishSuccess(reservationNo);
            return new LookupResult(LookupStatus.SUCCESS, reservationId.get());
        }

        finishFailure(reservationNo);
        return new LookupResult(LookupStatus.FAILED, null);
    }

    // 조회 시작 시 잠금·동시 시도 한도·상한을 확인하고 진행 중 시도를 등록한다. 다른 번호의 기록은 지우지 않는다.
    // synchronized: 잠금·동시 시도 수·상한 확인과 진행 중 등록을 함께 묶어 5회 초과 확인과 맵 동시 수정을 막는다
    private synchronized boolean beginLookup(String reservationNo) {
        Instant now = Instant.now(clock);
        Attempt old = attempts.get(reservationNo);

        if (old != null && old.lockedUntil() != null) {
            if (isLocked(old, now)) {
                return false;
            }
            // 잠금이 풀린 자기 기록은 새로 세기 위해 정리한다
            attempts.remove(reservationNo);
            old = null;
        }

        int existingFailures = (old == null ? 0 : old.failures());
        int active = inFlight.getOrDefault(reservationNo, 0);
        if (existingFailures + active >= MAX_FAILURES) {
            return false;
        }

        if (old == null && attempts.size() >= MAX_ATTEMPT_RECORDS) {
            cleanUpAttempts(now);
            if (attempts.size() >= MAX_ATTEMPT_RECORDS && !hasEvictableUnlocked(now)) {
                // shortcut: 상한(10,000개)이 전부 잠긴(차단 중인) 기록으로 차면 새 번호도 429로 거절한다. 잠금(10분)이 풀린 뒤에는 축출되어 다시 받을 수 있다.
                return false;
            }
        }

        inFlight.put(reservationNo, active + 1);
        return true;
    }

    // 휴대폰 확인 중 예외가 나면 진행 중 시도 수만 되돌린다
    private synchronized void cancelLookup(String reservationNo) {
        decrementInFlight(reservationNo);
    }

    // 조회에 성공하면 진행 중 시도와 자기 예약번호의 실패 기록만 지운다
    private synchronized void finishSuccess(String reservationNo) {
        decrementInFlight(reservationNo);
        attempts.remove(reservationNo);
    }

    // 조회가 실패했을 때만 실패 기록을 남기고, 상한이 가득 차면 만료 정리 뒤 미잠금 최소 실패 기록 하나를 지운다
    private synchronized void finishFailure(String reservationNo) {
        decrementInFlight(reservationNo);
        Instant now = Instant.now(clock);
        Attempt old = attempts.get(reservationNo);

        if (old == null && attempts.size() >= MAX_ATTEMPT_RECORDS) {
            cleanUpAttempts(now);
            if (attempts.size() >= MAX_ATTEMPT_RECORDS && !evictLowestFailureOldestUnlocked(now)) {
                // shortcut: 확인 도중 상한(10,000개)이 전부 잠긴 기록으로 바뀌면 잠긴 기록을 지우지 않고 이번 실패 기록만 생략한다.
                return;
            }
        }

        if (old != null) {
            attempts.remove(reservationNo);
            if (old.lockedUntil() != null && !now.isBefore(old.lockedUntil())) {
                old = null;
            }
        }

        int failures = (old == null ? 0 : old.failures()) + 1;

        Instant lockedUntil = (old == null ? null : old.lockedUntil());
        if (failures == MAX_FAILURES) {
            lockedUntil = now.plus(LOCK_TIME);
        }

        attempts.put(reservationNo, new Attempt(Math.min(failures, MAX_FAILURES + 1), lockedUntil, now));
    }

    // 진행 중 시도 수를 1 줄이고 0이 되면 맵에서 지운다
    private void decrementInFlight(String reservationNo) {
        int active = inFlight.getOrDefault(reservationNo, 0);
        if (active <= 1) {
            inFlight.remove(reservationNo);
        } else {
            inFlight.put(reservationNo, active - 1);
        }
    }

    // 현재 지울 수 있는(잠기지 않았거나 잠금이 만료된) 기록이 하나라도 있는지 확인한다
    private boolean hasEvictableUnlocked(Instant now) {
        for (Attempt attempt : attempts.values()) {
            if (!isLocked(attempt, now)) {
                return true;
            }
        }
        return false;
    }

    // 잠기지 않은(또는 잠금이 만료된) 기록 중 실패 횟수가 가장 적고 가장 오래된 기록 하나를 지운다
    private boolean evictLowestFailureOldestUnlocked(Instant now) {
        String victimKey = null;
        int minFailures = Integer.MAX_VALUE;

        for (Map.Entry<String, Attempt> entry : attempts.entrySet()) {
            Attempt attempt = entry.getValue();
            if (isLocked(attempt, now)) {
                continue;
            }
            int effectiveFailures = (attempt.lockedUntil() != null) ? 0 : attempt.failures();
            if (effectiveFailures < minFailures) {
                minFailures = effectiveFailures;
                victimKey = entry.getKey();
                if (minFailures == 0) {
                    break;
                }
            }
        }

        if (victimKey == null) {
            return false;
        }
        attempts.remove(victimKey);
        return true;
    }

    // 현재 잠금 기간이 남아 차단 중인 기록인지 확인한다
    private static boolean isLocked(Attempt attempt, Instant now) {
        return attempt.lockedUntil() != null && now.isBefore(attempt.lockedUntil());
    }

    //예약 하나에 쓸 조회 확인 토큰
    public IssuedToken issue(long reservationId) {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant expiresAt = Instant.now(clock).plus(ACCESS_TTL);

        tokens.put(hash(token), new TokenEntry(reservationId, expiresAt));
        return new IssuedToken(token, expiresAt);
    }

    //토큰이 만료되었는지, 해당 예약의 토큰인지 확인
    public boolean verify(String token, long reservationId) {
        if(token == null || token.isBlank()) return false;

        TokenEntry entry = tokens.get(hash(token));
        if (entry == null) return false;

        if(!Instant.now(clock).isBefore(entry.expiresAt())) return false;

        if(entry.reservationId() != reservationId) return false;

        return true;
    }

    //만료된 토큰과 하루 지난 실패 기록 제거
    @Scheduled(fixedDelay = 10, timeUnit = TimeUnit.MINUTES)
    public void cleanUp() {
        Instant now = Instant.now(clock);

        tokens.values().removeIf(entry -> !now.isBefore(entry.expiresAt()));
        cleanUpAttempts(now);
    }

    // 하루 지난 실패 기록을 제거한다
    private synchronized void cleanUpAttempts(Instant now) {
        attempts.values().removeIf(attempt -> !now.isBefore(attempt.lastFailedAt().plus(ATTEMPT_KEEP)));
    }



    //SHA-256 생성
    private static String hash(String token) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);

        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없습니다.", e);
        }
    }


}
