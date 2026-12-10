-- 로컬 개발용 예시 데이터를 #240(국내 당일 체험)에 맞춘다. 02_product_sample.sql 뒤에 한 번 돈다.
-- *_sample.sql 파일은 일반 시험 DB 및 운영 DB에 넣지 않는다.
-- 02는 이미 병합된 스크립트라 고치지 않고 이 파일에서 바꾼다(AGENTS.md 「DB」). 이미 DB가 있는 PC는 이 파일만 한 번 돌린다.
begin;

-- ── 카테고리 (erd.md 3.1 · requirements.md 4.3) ──
-- 국내여행 › 화성 · 제주 · 서울 · 강원도 · 남부 · 체험. 체험은 최상위가 아니라 국내여행의 맨 뒤 하위 카테고리다.
update category set name = '강원도' where id = 14 and name = '강원';
insert into category (parent_id, name, display_order, visible)
select 1, '남부', 5, true
where not exists (select 1 from category where parent_id = 1 and name = '남부');
update category set parent_id = 1, display_order = 6 where id = 3 and parent_id is null;

-- ── 요트 체험(상품 2)의 출발건 (erd.md 3.5) ──
-- 체험은 시간 회차 없이 날짜로 예약한다. 하루 세 회차(10:00·14:00·16:30) 중 첫 회차(번호 끝자리 0)만 남긴다.
-- 예약이 가리키는 출발건은 지우지 않는다 — 로컬에서 신청해 본 예약이 있으면 그 회차는 그대로 둔다.
-- 일반 상품의 같은 날 출발(항공편이 다른 출발건)은 건드리지 않는다.
create temporary table extra_slot on commit drop as
select d.id
from travel_departure d
where d.product_id = 2
  and d.id % 10 <> 0
  and not exists (select 1 from reservation r where r.departure_id = d.id);

delete from departure_price where departure_id in (select id from extra_slot);
delete from travel_departure where id in (select id from extra_slot);

commit;
