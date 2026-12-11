-- A-22 출발일 일괄 등록의 재시도 키 (docs/api/product.md A-22, docs/erd.md 3.5).
-- 같은 요청 키로 다시 보내면 지문을 견줘 처음 만든 출발건을 돌려주거나 409를 낸다. 동시에 같은 키가 와도
-- (요청 키, 줄 번호) 유일 제약이 하나만 남긴다. 기존 출발건과 개별 등록(A-21)은 세 칸을 비워 둔다.
begin;

alter table travel_departure
    add column bulk_request_id   uuid,
    add column bulk_seq          integer check (bulk_seq >= 0),
    add column bulk_request_hash varchar(64),
    add constraint travel_departure_bulk_all_or_none check (
        (bulk_request_id is null and bulk_seq is null and bulk_request_hash is null)
        or (bulk_request_id is not null and bulk_seq is not null and bulk_request_hash is not null)),
    add constraint travel_departure_bulk_request_unique unique (bulk_request_id, bulk_seq);

commit;
