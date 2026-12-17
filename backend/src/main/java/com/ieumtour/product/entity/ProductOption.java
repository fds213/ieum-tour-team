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

/** 상품별 추가 요금 설정(erd.md 3.25). 숨길 때도 같은 행과 ID를 보존한다. */
@Entity
@Table(name = "product_option")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductOption extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, updatable = false)
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(name = "option_type", nullable = false, updatable = false, length = 20)
    private ProductOptionType optionType;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Column(name = "price", nullable = false)
    private long price;

    @Column(name = "visible", nullable = false)
    private boolean visible;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 상품의 첫 1인실 옵션을 만들고 작성자와 수정자를 기록한다. */
    public static ProductOption createSingleRoom(Product product, String name, long price, boolean visible, long adminId) {
        ProductOption option = new ProductOption();
        option.product = product;
        option.optionType = ProductOptionType.SINGLE_ROOM;
        option.createdBy = adminId;
        option.update(name, price, visible, adminId);
        return option;
    }

    /** 기존 옵션의 번호와 작성자를 보존하고 설정과 수정자를 바꾼다. */
    public void update(String name, long price, boolean visible, long adminId) {
        this.name = name;
        this.price = price;
        this.visible = visible;
        this.updatedBy = adminId;
    }
}
