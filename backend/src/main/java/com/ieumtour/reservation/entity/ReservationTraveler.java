package com.ieumtour.reservation.entity;

import com.ieumtour.common.entity.BaseTimeEntity;
import com.ieumtour.product.entity.AgeType;
import com.ieumtour.reservation.dto.ReservationSaveCommand.Traveler;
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
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "reservation_traveler")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationTraveler extends BaseTimeEntity {

    public enum Gender { MALE, FEMALE }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private Reservation reservation;

    @Enumerated(EnumType.STRING)
    @Column(name = "age_type", nullable = false, length = 10)
    private AgeType ageType;

    @Column(name = "name", nullable = false, length = 50)
    private String name;

    @Column(name = "birth_date", nullable = false)
    private LocalDate birthDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", nullable = false, length = 10)
    private Gender gender;

    @Column(name = "phone", nullable = false, length = 11)
    private String phone;

    @Column(name = "email", nullable = false, length = 254)
    private String email;

    @Column(name = "price", nullable = false)
    private long price;

    /** 여행자 정보와 신청 시점의 가격을 연결한다. */
    public ReservationTraveler(Reservation reservation, Traveler traveler) {
        this.reservation = reservation;
        this.ageType = traveler.ageType();
        this.name = traveler.name();
        this.birthDate = traveler.birthDate();
        this.gender = traveler.gender();
        this.phone = traveler.phone();
        this.email = traveler.email();
        this.price = traveler.price();
    }
}
