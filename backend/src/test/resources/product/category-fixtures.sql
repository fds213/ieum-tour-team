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
