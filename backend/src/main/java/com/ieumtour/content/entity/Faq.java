package com.ieumtour.content.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 고객 FAQ와 공개 설정(erd.md 3.18). */
@Entity
@Table(name = "faq")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Faq {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50)
    private String category;

    @Column(nullable = false, length = 300)
    private String question;

    @Column(name = "answer_html", nullable = false)
    private String answerHtml;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(nullable = false)
    private boolean visible;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 새 FAQ의 최초 등록 정보와 편집값을 기록한다. */
    public static Faq create(String category, String question, String answerHtml, boolean visible,
                             int displayOrder, long adminId, Instant createdAt) {
        Faq faq = new Faq();
        faq.createdBy = adminId;
        faq.createdAt = createdAt;
        faq.update(category, question, answerHtml, visible, displayOrder, adminId, createdAt);
        return faq;
    }

    /** 서비스가 잠금 아래에서 정한 표시 순서와 수정 시각을 함께 저장한다. */
    public void update(String category, String question, String answerHtml, boolean visible,
                       int displayOrder, long adminId, Instant updatedAt) {
        this.category = category;
        this.question = question;
        this.answerHtml = answerHtml;
        this.visible = visible;
        this.displayOrder = displayOrder;
        this.updatedBy = adminId;
        this.updatedAt = updatedAt;
    }

    /** 순서만 바꿀 때는 수정자와 수정 시각을 보존한다. */
    public void changeDisplayOrder(int displayOrder) {
        this.displayOrder = displayOrder;
    }
}
