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
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 출발건 {@code travel_departure} (erd.md 3.5). 한 상품의 한 번의 출발: 날짜·정원·예약 인원·상태.
 *
 * <p>{@code reservedPax}는 예약 영역이 예약을 만들거나 상태를 바꾸는 트랜잭션 안에서만 고친다(erd.md 5.2).
 * 좌석을 잡는 방법은 예약 담당이 정한다(AGENTS.md 「핵심 로직」).
 */
@Entity
@Table(name = "travel_departure")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Departure extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(name = "departure_code")
    private String departureCode;

    @Column(name = "departure_date")
    private LocalDate departureDate;

    @Column(name = "return_date")
    private LocalDate returnDate;

    /** 그 장소의 시각(시간대 없음). 하루에 여러 회차가 있는 체험 상품에 쓴다 */
    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "departure_place")
    private String departurePlace;

    @Column(name = "flight_info")
    private String flightInfo;

    @Column(name = "min_pax")
    private int minPax;

    @Column(name = "max_pax")
    private int maxPax;

    @Column(name = "reserved_pax")
    private int reservedPax;

    /** 비면 출발일 전날까지(한국 날짜) [가정] */
    @Column(name = "booking_deadline")
    private Instant bookingDeadline;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private DepartureStatus status;

    @Column(name = "admin_note")
    private String adminNote;

    /** 남은 자리. 예약 인원이 정원을 넘었으면(오버부킹 [미확정]) 0. */
    public int remainingPax() {
        return Math.max(maxPax - reservedPax, 0);
    }

    /** 자리를 잡는다 — 예약 인원을 늘린다. 예약할 수 있는지·정원 검사는 {@code DepartureSeatService}가 먼저 한다. */
    public void occupy(int seats) {
        this.reservedPax += seats;
    }

    /** 자리를 푼다 — 예약 인원을 줄인다. 0 아래로 내려가면 부르는 쪽의 잘못이라 {@link IllegalStateException}을 던진다. */
    public void release(int seats) {
        if (this.reservedPax < seats) {
            throw new IllegalStateException(
                    "예약 인원(" + this.reservedPax + ")보다 많이 풀 수 없다: 출발건 " + this.id + ", 풀려는 자리 " + seats);
        }
        this.reservedPax -= seats;
    }

    /** 상태를 바꾼다. 갈 수 있는지는 {@code AdminDepartureService}가 먼저 확인한다. */
    public void changeStatus(DepartureStatus next) {
        this.status = next;
    }
}
