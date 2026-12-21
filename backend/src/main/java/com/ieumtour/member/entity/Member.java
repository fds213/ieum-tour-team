package com.ieumtour.member.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.*;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

@Entity
@Table(name = "member")
@DynamicUpdate // 로그인 시각을 쓸 때 다른 요청이 바꾼 회원 상태를 덮어쓰지 않는다.
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member extends BaseTimeEntity {
    public enum Status { ACTIVE, DISABLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;
    @Column(name = "name")
    private String name;
    @Column(name = "phone")
    private String phone;
    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private Status status = Status.ACTIVE;
    @Column(name = "last_login_at")
    private Instant lastLoginAt;
    @Column(name = "email")
    private String email;
    @Column(name = "password_hash")
    private String passwordHash;
    @Column(name = "failed_login_count")
    private int failedLoginCount;
    @Column(name = "locked_until")
    private Instant lockedUntil;
    @Column(name = "session_version")
    private int sessionVersion;

    /** 가입만으로는 로그인 시각을 기록하지 않는다. */
    public Member(String name, String phone) {
        this.name = name;
        this.phone = phone;
    }

    /** 자체·소셜 로그인에 성공한 회원의 마지막 로그인 시각을 기록한다. */
    public void loggedIn(Instant now) {
        lastLoginAt = now;
    }

    /** 잠금이 끝나는 시각부터 다시 비밀번호를 확인한다. */
    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** 다섯 번 연속으로 틀리면 10분간 잠그고 횟수를 0으로 돌린다. */
    public void recordLoginFailure(Instant now) {
        failedLoginCount++;
        if (failedLoginCount >= 5) {
            lockedUntil = now.plus(Duration.ofMinutes(10));
            failedLoginCount = 0;
        }
    }

    /** 재설정 시 마지막 로그인 시각은 그대로 두고 모든 이전 로그인을 무효화한다. */
    public void resetPassword(String hash) {
        passwordHash = hash;
        failedLoginCount = 0;
        lockedUntil = null;
        sessionVersion++;
    }

    /** 자체 로그인에 성공하면 지난 잠금과 연속 실패 기록을 모두 지운다. */
    public void recordLoginSuccess(Instant now) {
        failedLoginCount = 0;
        lockedUntil = null;
        loggedIn(now);
    }
}
