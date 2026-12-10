-- 예약 신청 시험 데이터. 시험의 시계는 2026-12-01 12:00 한국 시간(FixedClockConfig).
-- 시험마다 넣고 지운다 — 신청은 좌석 수를 바꾼다.

insert into category (id, parent_id, name, display_order, visible) values
    (1, null, '국내여행', 1, true);

-- 401: 판매 중, 1인 정액 예약금 10만 원, 잔금은 출발 14일 전. 402: 숨긴 상품
insert into travel_product (id, product_code, category_id, name, product_type, region_type,
                            nights, days, default_min_pax, default_max_pax, deposit_type, deposit_amount,
                            balance_due_days, status, visible) values
    (401, 'APPLY-401', 1, '신청 시험 상품', 'PACKAGE', 'DOMESTIC', 2, 3, 1, 20, 'FIXED', 100000, 14, 'ON_SALE', true),
    (402, 'APPLY-402', 1, '숨긴 상품', 'PACKAGE', 'DOMESTIC', 2, 3, 1, 20, 'FIXED', 100000, 14, 'ON_SALE', false);

insert into travel_departure (id, product_id, departure_date, return_date, min_pax, max_pax, reserved_pax,
                              booking_deadline, status) values
    (4001, 401, '2026-12-20', '2026-12-22', 1, 20, 5, null, 'OPEN'),   -- 예약금 방식 가능(잔금 기한 12-06 > 첫 입금 기한 12-03)
    (4002, 401, '2026-12-10', '2026-12-12', 1, 20, 5, null, 'OPEN'),   -- 잔금 기한 11-26이 지나 전액만
    (4003, 402, '2026-12-20', '2026-12-22', 1, 20, 5, null, 'OPEN');   -- 숨긴 상품의 출발건

-- 유아 가격은 넣지 않는다(가격표에 없는 연령)
insert into departure_price (departure_id, age_type, price) values
    (4001, 'ADULT', 500000), (4001, 'CHILD', 450000),
    (4002, 'ADULT', 500000), (4002, 'CHILD', 450000),
    (4003, 'ADULT', 500000), (4003, 'CHILD', 450000);

-- 국내 상품 예약에 필요한 시행 중 약관 세 가지.
insert into terms (id, terms_type, title, version, content_html, effective_at) values
    (4101, 'SERVICE', '이용약관', '신청 시험 판', '<p>시험 약관</p>', '2026-11-01 00:00:00+09'),
    (4102, 'PRIVACY_CONSENT', '개인정보 수집·이용 동의', '신청 시험 판', '<p>시험 약관</p>', '2026-11-01 00:00:00+09'),
    (4103, 'DOMESTIC_TRAVEL', '국내여행 표준약관', '신청 시험 판', '<p>시험 약관</p>', '2026-11-01 00:00:00+09');
