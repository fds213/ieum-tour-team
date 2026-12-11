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
import java.util.UUID;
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

    /** 시작 시각(선택, 그 장소의 시각 — 시간대 없음). 체험은 시간 회차 없이 날짜로 예약한다(requirements.md 4.3) */
    @Column(name = "start_time")
    private LocalTime startTime;

    @Column(name = "departure_place")
    private String departurePlace;

    @Column(name = "flight_info")
    private String flightInfo;

    @Column(name = "min_pax")
    private int minPax;

    /** 비우면(null) 인원 제한 없음 — 마감일시까지 계속 받는다(#110). 표의 naver_quota 칸은 쓰지 않는다 [가정] */
    @Column(name = "max_pax")
    private Integer maxPax;

    @Column(name = "reserved_pax")
    private int reservedPax;

    /** 등록할 때 비우면 서버가 출발 3일 전 23:59:59(한국 시간)로 채운다. 비어 있는 옛 출발건은 출발일 전날까지 [가정] */
    @Column(name = "booking_deadline")
    private Instant bookingDeadline;

    @Enumerated(EnumType.STRING)
    @Column(name = "status")
    private DepartureStatus status;

    @Column(name = "admin_note")
    private String adminNote;

    @Column(name = "created_by")
    private Long createdBy;

    @Column(name = "updated_by")
    private Long updatedBy;

    /** 일괄 등록(A-22)의 요청 키·줄 번호·요청 지문. 개별 등록(A-21)은 비운다. 만든 뒤 바꾸지 않는다 */
    @Column(name = "bulk_request_id", updatable = false)
    private UUID bulkRequestId;

    @Column(name = "bulk_seq", updatable = false)
    private Integer bulkSeq;

    @Column(name = "bulk_request_hash", updatable = false)
    private String bulkRequestHash;

    /** 남은 자리. 최대 인원이 비었으면 null(제한 없음), 예약 인원이 정원을 넘었으면 0. */
    public Integer remainingPax() {
        return maxPax == null ? null : Math.max(maxPax - reservedPax, 0);
    }

    /** 자리가 seats개 남았는가. 최대 인원이 비었으면 언제나 참. */
    public boolean hasRoomFor(int seats) {
        return maxPax == null || maxPax - reservedPax >= seats;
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

    /** 새 출발건을 만든다. 첫 상태는 언제나 준비중이고 예약 인원은 0 (product.md A-21 등록). */
    public static Departure register(Product product, Info info, Long adminId) {
        Departure departure = new Departure();
        departure.product = product;
        departure.status = DepartureStatus.READY;
        departure.reservedPax = 0;
        departure.createdBy = adminId;
        departure.update(info, adminId);
        return departure;
    }

    /** 일괄 등록(A-22)으로 만든 출발건에 요청 키·줄 번호·요청 지문을 남긴다. 저장하기 전에만 부른다. */
    public void markBulk(UUID requestId, int seq, String requestHash) {
        this.bulkRequestId = requestId;
        this.bulkSeq = seq;
        this.bulkRequestHash = requestHash;
    }

    /** 관리자가 고치는 칸을 바꾼다(등록·수정). 상태·예약 인원은 여기서 바꾸지 않는다. */
    public void update(Info info, Long adminId) {
        this.departureCode = info.departureCode();
        this.departureDate = info.departureDate();
        this.returnDate = info.returnDate();
        this.startTime = info.startTime();
        this.departurePlace = info.departurePlace();
        this.flightInfo = info.flightInfo();
        this.minPax = info.minPax();
        this.maxPax = info.maxPax();
        this.bookingDeadline = info.bookingDeadline();
        this.adminNote = info.adminNote();
        this.updatedBy = adminId;
    }

    /** 등록·수정에서 관리자가 정하는 칸. 기본값(마감일시)은 Service가 채워 넣는다. maxPax가 null이면 제한 없음. */
    public record Info(
            String departureCode,
            LocalDate departureDate,
            LocalDate returnDate,
            LocalTime startTime,
            String departurePlace,
            String flightInfo,
            int minPax,
            Integer maxPax,
            Instant bookingDeadline,
            String adminNote) {}
}
