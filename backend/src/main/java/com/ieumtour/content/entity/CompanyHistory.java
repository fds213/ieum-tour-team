package com.ieumtour.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/** 회사 연혁(erd.md 3.19). */
@Entity
@Table(name = "company_history")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CompanyHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private int year;

    @Column
    private Integer month;

    @Column(nullable = false, length = 300)
    private String content;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}
