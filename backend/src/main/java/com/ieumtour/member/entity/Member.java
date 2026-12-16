package com.ieumtour.member.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.*;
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

    /** 가입만으로는 로그인 시각을 기록하지 않는다. */
    public Member(String name, String phone) {
        this.name = name;
        this.phone = phone;
    }

    /** 소셜 계정을 확인한 뒤 사용 가능한 회원의 로그인 시각만 바꾼다. */
    public void loggedIn(Instant now) {
        lastLoginAt = now;
    }
}
