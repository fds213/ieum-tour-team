package com.ieumtour.content.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 공지사항(erd.md 3.17). */
@Entity
@Table(name = "notice")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Notice extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 200, nullable = false)
    private String title;

    @Column(name = "content_html", nullable = false)
    private String contentHtml;

    @Column(nullable = false)
    private boolean pinned;

    @Column(nullable = false)
    private boolean visible;

    @Column(name = "created_by", updatable = false)
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 관리자 공지를 만들고 세션에서 받은 관리자 번호를 기록한다. */
    public static Notice create(String title, String contentHtml, boolean pinned, boolean visible, long adminId) {
        Notice notice = new Notice();
        notice.createdBy = adminId;
        notice.update(title, contentHtml, pinned, visible, adminId);
        return notice;
    }

    /** 공지 편집값과 수정자를 갱신한다. */
    public void update(String title, String contentHtml, boolean pinned, boolean visible, long adminId) {
        this.title = title;
        this.contentHtml = contentHtml;
        this.pinned = pinned;
        this.visible = visible;
        this.updatedBy = adminId;
    }
}
