-- 출발건 네이버 몫과 가격 표 정가 (docs/erd.md 3.5, 3.6 — 이슈 #101, 요구사항 4.3)
-- 01의 travel_departure·departure_price에 칸을 더한다. 기존 줄은 네이버 몫 0(나누지 않음), 정가 없음(할인 없음)이 된다.
begin;

-- 3.5 네이버 몫. 홈페이지 몫 = max_pax - naver_quota. 0이면 정원 전체가 홈페이지 몫이다.
alter table travel_departure
    add column naver_quota integer not null default 0;

alter table travel_departure
    add constraint travel_departure_naver_quota check (naver_quota >= 0 and naver_quota <= max_pax);

-- 3.6 정가(할인 전 1인 가격). 비면 할인 없음. price는 지금처럼 실제로 받는 판매가다.
alter table departure_price
    add column list_price bigint;

alter table departure_price
    add constraint departure_price_list_price check (list_price is null or list_price > price);

commit;
