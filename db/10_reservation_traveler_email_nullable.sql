-- 여행자 이메일은 선택(docs/erd.md 3.8, 이슈 #97).
-- 기존 예약·여행자 데이터는 그대로 두고 05의 이메일 제약만 푼다.
begin;

alter table reservation_traveler
    alter column email drop not null;

commit;
