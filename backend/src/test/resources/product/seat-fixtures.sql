-- 좌석 잡기·풀기 시험 데이터(DepartureSeatServiceTest). 시험의 시계는 2026-12-01 12:00 한국 시간(FixedClockConfig).
-- 시험마다 넣고 지운다 — 좌석 시험은 예약 인원을 바꾸므로 시험끼리 데이터를 나눠 쓰면 안 된다.

insert into category (id, parent_id, name, display_order, visible) values
    (1, null, '국내여행', 1, true);

insert into travel_product (id, product_code, category_id, name, product_type, region_type,
                            nights, days, default_min_pax, default_max_pax, deposit_type, deposit_amount,
                            balance_due_days, status) values
    (301, 'SEAT-301', 1, '좌석 시험 상품', 'PACKAGE', 'DOMESTIC', 2, 3, 1, 20, 'FIXED', 100000, 14, 'ON_SALE');

-- 출발일은 모두 12-20. 출발건마다 시험 하나의 상황을 맡는다.
insert into travel_departure (id, product_id, departure_date, return_date, min_pax, max_pax, reserved_pax,
                              booking_deadline, status) values
    (3001, 301, '2026-12-20', '2026-12-22', 1, 1, 0, null, 'OPEN'),                         -- 동시 신청용(정원 1)
    (3002, 301, '2026-12-20', '2026-12-22', 1, 20, 19, null, 'OPEN'),                       -- 남은 자리 1
    (3003, 301, '2026-12-20', '2026-12-22', 1, 20, 20, null, 'OPEN'),                       -- 남은 자리 0
    (3004, 301, '2026-12-20', '2026-12-22', 1, 20, 5, '2026-12-01 12:00:01+09', 'OPEN'),    -- 마감 1초 전
    (3005, 301, '2026-12-20', '2026-12-22', 1, 20, 5, '2026-12-01 12:00:00+09', 'OPEN'),    -- 마감 시각 = 지금
    (3006, 301, '2026-12-20', '2026-12-22', 1, 20, 5, null, 'CANCELLED'),                   -- 행사취소
    (3007, 301, '2026-12-20', '2026-12-22', 1, 20, 5, null, 'CLOSED'),                      -- 관리자가 일찍 닫음
    (3008, 301, '2026-12-20', '2026-12-22', 1, 20, 5, '2026-11-30 18:00:00+09', 'OPEN'),    -- 마감일시 지남
    (3009, 301, '2026-12-20', '2026-12-22', 1, null, 5, null, 'OPEN'),                      -- 최대 인원 없음(제한 없음)
    (3010, 301, '2026-12-20', '2026-12-22', 1, null, 5, '2026-11-30 18:00:00+09', 'OPEN');  -- 최대 인원 없음, 마감일시 지남
