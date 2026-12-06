package com.ieumtour.common.entity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.time.Instant;
import lombok.Getter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 모든 표에 있는 {@code created_at}·{@code updated_at} (erd.md 0.2). 엔티티가 이 클래스를 상속하면 넣을 때·고칠 때 자동으로 찬다.
 *
 * <p>일시 칸(timestamptz)은 시간대 없는 한 순간({@link Instant})으로 담는다. 응답에 넣을 때는 {@code KoreaTime.toApi}로
 * {@code +09:00}을 붙인다.
 *
 * <p>작성자·수정자 칸({@code created_by}·{@code updated_by}, 관리자 번호)은 관리자가 입력·수정하는 표에만 있어(erd.md 0.2) 이 클래스에
 * 두지 않는다. 그 칸이 있는 표의 엔티티가 직접 두고(본보기: {@code member/entity/AdminUser}), 넣을 번호는 컨트롤러가 로그인 정보
 * ({@code LoginAdmin})에서 꺼내 서비스에 넘긴다(이슈 #40).
 */
@Getter
@MappedSuperclass
public abstract class BaseTimeEntity {

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
