package com.ieumtour.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 예약 신청에서 동의한 약관 판의 기록. */
@Entity
@Table(name = "terms_agreement")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TermAgreement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "reservation_id", nullable = false, updatable = false)
    private long reservationId;

    @Column(name = "terms_id", nullable = false, updatable = false)
    private long termsId;

    @Column(name = "agreed_at", nullable = false, updatable = false)
    private Instant agreedAt;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    /** 저장한 예약에 약관 판과 서버 동의 시각을 기록한다. */
    public TermAgreement(long reservationId, long termsId, Instant agreedAt) {
        this.reservationId = reservationId;
        this.termsId = termsId;
        this.agreedAt = agreedAt;
    }
}
