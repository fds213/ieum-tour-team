package com.ieumtour.reservation.entity;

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

@Entity
@Table(name = "reservation_option")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationOption extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "reservation_id", nullable = false)
    private long reservationId;

    @Column(name = "option_id", nullable = false)
    private long optionId;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Column(name = "qty", nullable = false)
    private int qty;

    @Column(name = "price", nullable = false)
    private long price;

    /** 신청 시점의 옵션 이름과 단가, 선택 수량을 저장한다. */
    public ReservationOption(long reservationId, long optionId, String name, int qty, long price) {
        this.reservationId = reservationId;
        this.optionId = optionId;
        this.name = name;
        this.qty = qty;
        this.price = price;
    }
}
