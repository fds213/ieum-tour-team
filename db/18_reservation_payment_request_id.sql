-- A-32 입금 등록 재시도 키. 기존 행과 정정된 행을 그대로 보존한다.
begin;

alter table payment
    add column request_id uuid,
    add constraint payment_reservation_request_id_unique unique (reservation_id, request_id);

commit;
