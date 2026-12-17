insert into category (id, name, display_order, visible) values (1, '국내여행', 1, true);

insert into travel_product (id, product_code, category_id, name, product_type, region_type,
    nights, days, default_min_pax, default_max_pax, deposit_type, deposit_amount, balance_due_days, status, visible)
values (1, 'DASH-1', 1, '시험 여행', 'PACKAGE', 'DOMESTIC', 2, 3, 4, 20, 'FIXED', 1000, 14, 'ON_SALE', true);

-- 한국 시각 2026-12-01에서 31일 뒤라 출발 임박 목록에는 보이지 않는다.
insert into travel_departure (id, product_id, departure_date, return_date, min_pax, max_pax, reserved_pax, status)
values (1, 1, '2027-01-01', '2027-01-03', 4, 20, 3, 'OPEN');
