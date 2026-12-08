package com.ieumtour.product.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

/** 카테고리 {@code category} (erd.md 3.1). 2단계(상위 › 하위)까지. 지역 필터를 겸한다. */
@Entity
@Table(name = "category")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Category extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    /** 비면 상위 카테고리 */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Category parent;

    @Column(name = "name")
    private String name;

    @Column(name = "display_order")
    private int displayOrder;

    @Column(name = "visible")
    private boolean visible;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 관리자가 만든 카테고리(A-16). 노출순서는 서비스가 같은 단계의 맨 뒤로 정해 넘긴다. */
    public static Category create(String name, Category parent, boolean visible, int displayOrder, Long adminId) {
        Category category = new Category();
        category.parent = parent;
        category.displayOrder = displayOrder;
        category.createdBy = adminId;
        category.update(name, visible, adminId);
        return category;
    }

    /** 이름·노출과 수정자를 고친다(A-16). */
    public void update(String name, boolean visible, Long adminId) {
        this.name = name;
        this.visible = visible;
        this.updatedBy = adminId;
    }

    /** 다른 단계로 옮긴다. 노출순서는 서비스가 새 단계의 맨 뒤로 정해 넘긴다. */
    public void moveTo(Category parent, int displayOrder, Long adminId) {
        this.parent = parent;
        this.displayOrder = displayOrder;
        this.updatedBy = adminId;
    }

    /** 같은 단계 안의 노출순서를 바꾼다. 순서가 그대로면 아무것도 고치지 않는다(수정자·수정 시각도 그대로). */
    public void changeDisplayOrder(int displayOrder, Long adminId) {
        if (this.displayOrder != displayOrder) {
            this.displayOrder = displayOrder;
            this.updatedBy = adminId;
        }
    }

    /** 최상위 카테고리인가. 하위 카테고리는 이것만 상위로 둘 수 있다(2단계까지). */
    public boolean isTopLevel() {
        return parent == null;
    }

    /** 화면에 보일 경로: "국내여행 › 제주". 상위 카테고리면 이름 하나. */
    public String path() {
        return parent == null ? name : parent.getName() + " › " + name;
    }
}
