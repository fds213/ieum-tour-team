package com.ieumtour.product.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 출발건 × 연령 구분 1인 가격 {@code departure_price} (erd.md 3.6). 출발건마다 {@code ADULT} 행은 꼭 있다. */
@Entity
@Table(name = "departure_price")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class DeparturePrice extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "departure_id")
    private Departure departure;

    @Enumerated(EnumType.STRING)
    @Column(name = "age_type")
    private AgeType ageType;

    /** 원 단위 정수 */
    @Column(name = "price")
    private long price;

    @Column(name = "age_rule_text")
    private String ageRuleText;
}
