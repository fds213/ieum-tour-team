package com.ieumtour.content.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** TERMS의 약관 판(erd.md 3.15). */
@Entity
@Table(name = "terms")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Term extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "terms_type", length = 30, nullable = false)
    private TermType termsType;

    @Column(length = 200, nullable = false)
    private String title;

    @Column(length = 50, nullable = false)
    private String version;

    @Column(name = "content_html", nullable = false)
    private String contentHtml;

    @Column(name = "effective_at", nullable = false)
    private Instant effectiveAt;
}
