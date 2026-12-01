-- 상품 API 시험 데이터. 시험의 시계는 2026-12-01 12:00 (한국 시간)으로 고정한다(FixedClockConfig).

insert into category (id, parent_id, name, display_order, visible) values
    (1, null, '국내여행', 1, true),
    (2, null, '해외여행', 2, false),   -- 숨긴 상위 → 하위(일본)도 고객에게 보이지 않는다
    (3, null, '체험', 3, true),
    (11, 1, '제주', 2, true),
    (12, 1, '화성', 1, true),
    (13, 1, '숨김지역', 3, false),
    (21, 2, '일본', 1, true);

insert into travel_product (id, product_code, category_id, name, summary, product_type, region_type, country_region,
                            nights, days, default_min_pax, default_max_pax, deposit_type, deposit_amount, deposit_rate,
                            balance_due_days, highlights_html, status, visible, display_order, updated_at) values
    (101, 'JJ-101', 11, '제주 오름 3일', '오름과 바다', 'PACKAGE', 'DOMESTIC', '제주 동부', 2, 3, 6, 20, 'FIXED', 100000, null,
     14, '<ul><li>오름</li></ul>', 'ON_SALE', true, 2, '2026-11-20 01:00:00+00'),
    (102, 'HS-102', 12, '화성 바닷길 당일', null, 'ACTIVITY', 'DOMESTIC', '경기 화성', 0, 1, 2, 12, 'RATE', null, 30,
     3, null, 'ON_SALE', true, 1, '2026-11-20 01:00:00+00'),
    (103, 'ZZ-103', 3, '100% 환불 특가 체험', null, 'ACTIVITY', 'DOMESTIC', null, 1, 2, 1, 10, 'FIXED', 0, null,
     0, null, 'ON_SALE', true, 3, '2026-11-20 01:00:00+00'),
    (104, 'JJ-104', 11, '숨긴 상품', null, 'PACKAGE', 'DOMESTIC', null, 2, 3, 6, 20, 'FIXED', 100000, null,
     14, null, 'ON_SALE', false, 5, '2026-11-20 01:00:00+00'),
    (105, 'JJ-105', 11, '준비중 상품', null, 'PACKAGE', 'DOMESTIC', null, 2, 3, 6, 20, 'FIXED', 100000, null,
     14, null, 'DRAFT', true, 5, '2026-11-20 01:00:00+00'),
    (106, 'JP-106', 21, '일본 상품', null, 'PACKAGE', 'OVERSEAS', '오사카', 3, 5, 6, 20, 'RATE', null, 20,
     21, null, 'ON_SALE', true, 4, '2026-11-20 01:00:00+00');

insert into product_image (id, product_id, image_type, file_url, alt_text, display_order) values
    (1, 101, 'GALLERY', 'https://cdn.test/101/g.jpg', '갤러리', 0),
    (2, 101, 'THUMBNAIL', 'https://cdn.test/101/t2.jpg', null, 1),
    (3, 101, 'THUMBNAIL', 'https://cdn.test/101/t1.jpg', '대표', 0),
    (4, 106, 'THUMBNAIL', 'https://cdn.test/106/t.jpg', null, 0);

insert into product_itinerary (id, product_id, day_no, title, content_html, hotel) values
    (1, 101, 2, '둘째 날', '<p>우도</p>', null),
    (2, 101, 1, '첫째 날', '<p>오름</p>', '성산 호텔');

-- 상품 101의 출발건: 한 달 치 목록과 "예약할 수 있는 출발건" 계산의 경계
insert into travel_departure (id, product_id, departure_date, return_date, start_time, departure_place, flight_info,
                              min_pax, max_pax, reserved_pax, booking_deadline, status) values
    (1001, 101, '2026-12-01', '2026-12-03', null, '김포', null, 6, 20, 0, null, 'OPEN'),          -- 오늘 출발: 마감(어제 23:59:59) 지남
    (1019, 101, '2026-12-02', '2026-12-04', null, '김포', null, 6, 20, 0, null, 'OPEN'),          -- 마감 오늘 23:59:59 → 예약 가능
    (1015, 101, '2026-12-03', '2026-12-05', null, '김포', null, 6, 20, 0, '2026-12-01 09:00:00+09', 'OPEN'), -- 마감 지남
    (1013, 101, '2026-12-05', '2026-12-07', null, '김포', null, 6, 20, 0, null, 'CLOSED'),        -- 관리자가 닫음
    (1014, 101, '2026-12-08', '2026-12-10', null, '김포', null, 6, 10, 10, null, 'OPEN'),         -- 정원 참
    (1011, 101, '2026-12-10', '2026-12-12', null, '김포', '가는 편 07:30 김포 출발', 6, 20, 5, null, 'OPEN'),
    (1010, 101, '2026-12-12', '2026-12-14', null, '김포', null, 6, 10, 12, null, 'OPEN'),         -- 정원 넘김 → 남은 자리 0
    (1012, 101, '2026-12-15', '2026-12-17', null, '김포', null, 6, 20, 10, null, 'GUARANTEED'),
    (1018, 101, '2026-12-20', '2026-12-22', null, '김포', null, 6, 20, 0, null, 'READY'),         -- 보이지 않음
    (1016, 101, '2026-11-30', '2026-12-02', null, '김포', null, 6, 20, 0, null, 'OPEN'),          -- 지난 출발일
    (1017, 101, '2027-01-12', '2027-01-14', '09:30', '김포', null, 6, 20, 0, '2027-01-05 18:00:00+09', 'OPEN'),
    (1022, 102, '2026-12-24', '2026-12-24', '14:00', '전곡항', null, 2, 12, 0, null, 'OPEN'),
    (1021, 102, '2026-12-24', '2026-12-24', '10:00', '전곡항', null, 2, 12, 0, null, 'OPEN'),
    (1051, 105, '2026-12-18', '2026-12-20', null, '김포', null, 6, 20, 0, null, 'OPEN'),
    (1061, 106, '2027-01-20', '2027-01-24', null, '인천', null, 6, 20, 12, '2027-01-10 18:00:00+09', 'GUARANTEED');

insert into departure_price (departure_id, age_type, price, age_rule_text) values
    (1011, 'INFANT', 50000, '만 2세 미만'),
    (1011, 'ADULT', 500000, '만 12세 이상'),
    (1011, 'CHILD', 450000, null),
    (1001, 'ADULT', 90000, null),
    (1019, 'ADULT', 600000, null),
    (1015, 'ADULT', 250000, null),
    (1013, 'ADULT', 300000, null),
    (1014, 'ADULT', 200000, null),
    (1010, 'ADULT', 150000, null),
    (1012, 'ADULT', 450000, null),
    (1018, 'ADULT', 100, null),
    (1016, 'ADULT', 100000, null),
    (1017, 'ADULT', 520000, null),
    (1022, 'ADULT', 59000, null),
    (1021, 'ADULT', 59000, null),
    (1051, 'ADULT', 330000, null),
    (1061, 'ADULT', 1200000, null);
