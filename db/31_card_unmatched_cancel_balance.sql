-- 맞지 않는 승인의 취소를 같은 키로 다시 보내기 전에 대조할 업체 잔액을 저장한다(이슈 #506, docs/erd.md 3.10.1).
-- 아직 쓰지 않은 취소 키에는 잔액이 없다. 이미 있는 주문도 비워 둔다.
begin;

alter table card_payment_attempt
    add column unmatched_cancel_balance bigint,
    add constraint card_attempt_unmatched_balance check (
        unmatched_cancel_balance is null
        or (unmatched_cancel_requested_at is not null and unmatched_cancel_balance > 0)
    );

commit;
