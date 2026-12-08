-- 출발건 최대 인원과 상품의 기본 최대 인원을 비울 수 있게 (docs/erd.md 3.2, 3.5, 5.2 — 이슈 #110·#95, requirements.md 4.3)
-- 01의 travel_product·travel_departure를 고친다. main에 들어간 01은 고치지 않는다(AGENTS.md 「DB」).
begin;

-- 비운 출발건은 인원 제한 없이 예약 마감일시까지 받는다. 검사 제약 max_pax >= min_pax와
-- naver_quota <= max_pax는 max_pax가 비면 알 수 없음(null)이 되어 통과하므로 그대로 둔다.
alter table travel_departure
    alter column max_pax drop not null;

-- 네이버 몫은 표에 두되 코드·API에서 쓰지 않는다 [가정](#110). 0보다 큰 값이 남아 있으면 naver_quota <= max_pax 제약 때문에
-- 관리자가 최대 인원을 그 몫보다 작게 줄일 수 없는데, 그 값을 고칠 화면·API가 없어진다. 그래서 기존 값을 0으로 돌린다.
update travel_departure
    set naver_quota = 0
    where naver_quota > 0;

-- 상품의 기본 최대 인원도 비울 수 있다(#95 — 상품 표 주인 결정). 비우면 그 상품으로 출발건을 만들 때 최대 인원도 빈 채로 채운다.
-- 검사 제약 default_max_pax >= default_min_pax는 값이 비면 통과하므로 그대로 둔다. 기본 최소 인원은 지금처럼 필수다.
alter table travel_product
    alter column default_max_pax drop not null;

commit;
