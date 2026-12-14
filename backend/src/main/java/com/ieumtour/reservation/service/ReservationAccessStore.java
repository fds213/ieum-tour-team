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
import java.util.HexFormat;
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
    // 예약번호 → 실패 기록
    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();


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
        Attempt ticket = countAttempt(reservationNo);

        if (ticket == null || ticket.failures() > MAX_FAILURES) {
            return new LookupResult(LookupStatus.LIMITED, null);
        }

        Optional<Long> reservationId = phoneCheck.get();

        if (reservationId.isPresent()) {
            attempts.remove(reservationNo);
            return new LookupResult(LookupStatus.SUCCESS, reservationId.get());
        }

        return new LookupResult(LookupStatus.FAILED, null);

    }


    // 시도 1번을 센다. 상한이 차서 새 번호를 받을 수 없으면 null.
    // synchronized: 상한 확인과 새 기록 추가 사이에 다른 번호가 끼어들면 상한을 넘는다
    private synchronized Attempt countAttempt(String reservationNo) {
        if (!attempts.containsKey(reservationNo) && attempts.size() >= MAX_ATTEMPT_RECORDS) {
            cleanUp();
            if (attempts.size() >= MAX_ATTEMPT_RECORDS) {
                return null;
            }
        }

        return attempts.compute(reservationNo, (no, old) -> {
            Instant now = Instant.now(clock);

            if(old != null && old.lockedUntil() != null && !now.isBefore(old.lockedUntil())) old = null;

            int failures = (old == null ? 0 : old.failures()) + 1;

            Instant lockedUntil = (old == null ? null : old.lockedUntil());
            if (failures == MAX_FAILURES) {
                lockedUntil = now.plus(LOCK_TIME);
            }

            return new Attempt(Math.min(failures, MAX_FAILURES +1), lockedUntil, now);
        });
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
