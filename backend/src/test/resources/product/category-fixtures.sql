-- A-16 카테고리 관리 시험 데이터(AdminCategoryApiTest). 시험마다 새로 넣고 product/cleanup.sql로 지운다.

insert into category (id, parent_id, name, display_order, visible) values
    (1, null, '국내여행', 1, true),
    (2, null, '해외여행', 2, true),
    (3, null, '빈 최상위', 3, true),
    (11, 1, '화성', 1, true),
    (12, 1, '제주', 2, true),
    (13, 1, '빈 지역', 3, false),
    (21, 2, '일본', 1, true);

-- 번호를 직접 넣었으니 새 카테고리 번호가 겹치지 않게 다음 번호를 맞춘다.
select setval(pg_get_serial_sequence('category', 'id'), (select max(id) from category));

-- 준비중·숨김 상품도 카테고리를 쓰는 것으로 본다(삭제 409).
insert into travel_product (id, product_code, category_id, name, product_type, region_type, nights, days,
                            default_min_pax, default_max_pax, deposit_type, deposit_amount, balance_due_days,
                            status, visible, display_order) values
    (101, 'A16-101', 12, '제주 준비중 숨김 상품', 'PACKAGE', 'DOMESTIC', 2, 3, 6, 20, 'FIXED', 100000, 14,
     'DRAFT', false, 1);
