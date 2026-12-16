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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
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
    // 예약번호 → 실패 기록 (synchronized 안에서만 접근)
    private final Map<String, Attempt> attempts = new HashMap<>();
    // 확인 중이 아닌 실패 기록을 만료 순으로 관리한다 (synchronized 안에서만 접근).
    private final TreeSet<AttemptExpiry> attemptExpiries = new TreeSet<>(
            Comparator.comparing(AttemptExpiry::lastFailedAt).thenComparing(AttemptExpiry::reservationNo));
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
    private record AttemptExpiry(String reservationNo, Instant lastFailedAt) { }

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

    // 조회 시작 시 잠금·동시 시도 한도(5회)·상한(1만 개)을 확인하고 진행 중 시도를 등록한다. 만료 전 기록은 지우지 않는다.
    // synchronized: 잠금·동시 시도 수·상한 확인과 진행 중 등록을 함께 묶어 5회 초과 확인과 상한 초과·맵 동시 수정을 막는다
    private synchronized boolean beginLookup(String reservationNo) {
        Instant now = Instant.now(clock);
        Attempt old = attempts.get(reservationNo);

        if (old != null && old.lockedUntil() != null) {
            if (isLocked(old, now)) {
                return false;
            }
            // 잠금이 풀린 자기 기록은 새로 세기 위해 정리한다
            removeAttempt(reservationNo);
            old = null;
        }

        int existingFailures = (old == null ? 0 : old.failures());
        int active = inFlight.getOrDefault(reservationNo, 0);
        if (existingFailures + active >= MAX_FAILURES) {
            return false;
        }

        if (old == null && active == 0 && occupiedSlots() >= MAX_ATTEMPT_RECORDS) {
            cleanUpAttempts(now);
            if (occupiedSlots() >= MAX_ATTEMPT_RECORDS) {
                // shortcut: 상한이 만료 전 기록으로 가득 차면 새 번호 조회가 429(24시간 지나면 풀림), 보관 기간·상한을 정하면 조정
                return false;
            }
        }

        if (old != null && active == 0) {
            attemptExpiries.remove(new AttemptExpiry(reservationNo, old.lastFailedAt()));
        }
        inFlight.put(reservationNo, active + 1);
        return true;
    }

    // 휴대폰 확인 중 예외가 나면 진행 중 시도 수만 되돌린다
    private synchronized void cancelLookup(String reservationNo) {
        decrementInFlight(reservationNo);
        Attempt attempt = attempts.get(reservationNo);
        if (attempt != null && !inFlight.containsKey(reservationNo)) {
            attemptExpiries.add(new AttemptExpiry(reservationNo, attempt.lastFailedAt()));
        }
    }

    // 조회에 성공하면 진행 중 시도와 자기 예약번호의 실패 기록만 지운다
    private synchronized void finishSuccess(String reservationNo) {
        decrementInFlight(reservationNo);
        removeAttempt(reservationNo);
    }

    // 조회가 실패했을 때 실패 기록을 남긴다. 만료 전 기존 기록은 지우지 않는다.
    private synchronized void finishFailure(String reservationNo) {
        decrementInFlight(reservationNo);
        Instant now = Instant.now(clock);
        Attempt old = attempts.get(reservationNo);

        if (old == null && attempts.size() >= MAX_ATTEMPT_RECORDS) {
            cleanUpAttempts(now);
            if (attempts.size() >= MAX_ATTEMPT_RECORDS) {
                return;
            }
        }

        if (old != null && old.lockedUntil() != null && !now.isBefore(old.lockedUntil())) {
            old = null;
        }

        int failures = (old == null ? 0 : old.failures()) + 1;

        Instant lockedUntil = (old == null ? null : old.lockedUntil());
        if (failures == MAX_FAILURES) {
            lockedUntil = now.plus(LOCK_TIME);
        }

        attempts.put(reservationNo, new Attempt(Math.min(failures, MAX_FAILURES + 1), lockedUntil, now));
        if (!inFlight.containsKey(reservationNo)) {
            attemptExpiries.add(new AttemptExpiry(reservationNo, now));
        }
    }

    // 저장된 실패 기록과 아직 기록이 없는 진행 중 새 번호의 점유 자리 수를 합산한다
    private int occupiedSlots() {
        int count = attempts.size();
        if (count >= MAX_ATTEMPT_RECORDS) {
            return count;
        }
        for (String key : inFlight.keySet()) {
            if (!attempts.containsKey(key)) {
                count++;
            }
        }
        return count;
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

    // 실패 기록과 만료 인덱스에서 같은 번호를 지운다.
    private void removeAttempt(String reservationNo) {
        Attempt removed = attempts.remove(reservationNo);
        if (removed != null) {
            attemptExpiries.remove(new AttemptExpiry(reservationNo, removed.lastFailedAt()));
        }
    }

    // 만료 순서의 앞에서부터 하루 지난 실패 기록만 제거한다.
    private synchronized void cleanUpAttempts(Instant now) {
        while (!attemptExpiries.isEmpty() && !now.isBefore(attemptExpiries.first().lastFailedAt().plus(ATTEMPT_KEEP))) {
            attempts.remove(attemptExpiries.pollFirst().reservationNo());
        }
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
