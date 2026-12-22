-- 예약이 실제로 확보한 좌석 수를 저장한다(이슈 #450).
-- 기존 예약은 신청 당시 수량을 확인하기 전까지 미기록으로 둔다.
begin;

alter table reservation
    add column occupied_seats integer,
    add constraint reservation_occupied_seats_nonnegative check (occupied_seats >= 0);

commit;
