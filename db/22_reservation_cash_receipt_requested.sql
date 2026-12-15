-- 현금영수증 신청 여부를 저장한다. 기존 예약은 미기록 상태로 둔다.
begin;

alter table reservation
    add column cash_receipt_requested boolean;

commit;
