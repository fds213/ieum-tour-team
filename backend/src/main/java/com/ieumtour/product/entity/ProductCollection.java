package com.ieumtour.product.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 관리자가 구성하는 상품 묶음(ERD 3.24). */
@Entity
@Table(name = "product_collection")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductCollection {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "name")
    private String name;

    @Column(name = "display_order")
    private int displayOrder;

    @Column(name = "visible")
    private boolean visible;
}
