-- 출발건 최대 인원을 비울 수 있게 (docs/erd.md 3.5, 5.2 — 이슈 #110, requirements.md 4.3)
-- 01의 travel_departure를 고친다. main에 들어간 01은 고치지 않는다(AGENTS.md 「DB」).
begin;

-- 비운 출발건은 인원 제한 없이 예약 마감일시까지 받는다. 검사 제약 max_pax >= min_pax와
-- naver_quota <= max_pax는 max_pax가 비면 알 수 없음(null)이 되어 통과하므로 그대로 둔다.
alter table travel_departure
    alter column max_pax drop not null;

commit;
