-- A-14 일정 시험 데이터(AdminProductItineraryApiTest). 시험마다 새로 넣고 product/cleanup.sql로 지운다.
-- 201: 일정 셋(넣는 순서를 일차 순과 다르게 — 읽을 때 일차 순으로 정렬하는지 본다), 수정자 9002
-- 202: 일정 없는 준비중·숨김 상품

insert into category (id, parent_id, name, display_order, visible) values
    (1, null, '국내여행', 1, true),
    (11, 1, '제주', 1, true);

insert into travel_product (id, product_code, category_id, name, product_type, region_type, nights, days,
                            default_min_pax, default_max_pax, deposit_type, deposit_amount, balance_due_days,
                            status, visible, display_order, created_by, updated_by) values
    (201, 'A14-201', 11, '제주 3일', 'PACKAGE', 'DOMESTIC', 2, 3, 6, 20, 'FIXED', 100000, 14,
     'ON_SALE', true, 1, 9002, 9002),
    (202, 'A14-202', 11, '일정 없는 숨김 상품', 'PACKAGE', 'DOMESTIC', 2, 3, 6, 20, 'FIXED', 100000, 14,
     'DRAFT', false, 2, 9002, 9002);

insert into product_itinerary (id, product_id, day_no, title, content_html, hotel, meal_breakfast, meal_lunch, meal_dinner) values
    (1, 201, 2, '우도', null, null, '호텔식', null, null),
    (2, 201, 1, '김포 → 제주, 성산', '<p>성산일출봉</p>', '성산 바다호텔', '불포함', '고기국수', '흑돼지 구이'),
    (3, 201, 3, '제주 → 김포', null, null, null, null, null);

-- 번호를 직접 넣었으니 새 일차 번호가 겹치지 않게 다음 번호를 맞춘다.
select setval(pg_get_serial_sequence('product_itinerary', 'id'), (select max(id) from product_itinerary));
