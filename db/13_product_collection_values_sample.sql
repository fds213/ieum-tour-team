-- 로컬 개발용 가짜 묶음. 13_product_collection_table.sql과 02_product_sample.sql 뒤에 실행한다.
-- *_sample.sql 파일은 일반 시험 DB 및 운영 DB에 넣지 않는다.
-- id는 넣지 않는다 — 직접 넣으면 자동 번호가 따라오지 않아 관리자가 새로 만들 때 번호가 겹친다.
begin;

insert into product_collection (name, display_order) values ('추천 상품', 1);

-- 02의 예시 상품 3·1·7을 이 순서로 넣는다.
insert into product_collection_item (collection_id, product_id, display_order)
select collection.id, item.product_id, item.display_order
from product_collection collection
cross join (values (3, 1), (1, 2), (7, 3)) as item (product_id, display_order)
where collection.name = '추천 상품';

commit;
