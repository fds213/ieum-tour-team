-- 로컬 개발용 예시 데이터를 #240(국내 당일 체험)에 맞춘다. 02_product_sample.sql 뒤에 한 번 돈다.
-- *_sample.sql 파일은 일반 시험 DB 및 운영 DB에 넣지 않는다.
-- 02는 이미 병합된 스크립트라 고치지 않고 이 파일에서 바꾼다(AGENTS.md 「DB」). 이미 DB가 있는 PC는 이 파일만 한 번 돌린다.
-- 02가 넣은 예시 그대로인 것만 바꾼다. 관리자 화면에서 직접 넣거나 고친 데이터는 건드리지 않는다. 여러 번 돌려도 결과가 같다.
begin;

-- ── 카테고리 (erd.md 3.1 · requirements.md 4.3) ──
-- 국내여행 › 화성 · 제주 · 서울 · 강원도 · 남부 · 체험. 체험은 최상위가 아니라 국내여행의 맨 뒤 하위 카테고리다.
-- 02가 넣은 최상위 「체험」(3)만 옮긴다. 관리자가 이름을 바꿨으면 다른 메뉴로 쓰는 것일 수 있어 옮기지 않고 멈춘다.
-- 메뉴는 두 단계까지라, 최상위 「체험」 아래에 하위 카테고리가 있어도 옮기지 않고 멈춘다.
do $$
declare
    renamed text;
begin
    select name into renamed from category where id = 3 and parent_id is null and name <> '체험';
    if renamed is not null then
        raise exception '카테고리 3번이 「체험」이 아니라 「%」로 바뀌어 있어 국내여행 아래로 옮기지 않았습니다. 관리자 화면(A-16)에서 체험을 국내여행 아래에 직접 두거나, 3번 이름을 「체험」으로 되돌린 뒤 이 파일을 다시 돌려 주세요.', renamed;
    end if;
    if exists (select 1 from category where id = 3 and parent_id is null)
       and exists (select 1 from category where parent_id = 3) then
        raise exception '카테고리 「체험」(3) 아래에 하위 카테고리가 있어 국내여행 아래로 옮기면 세 단계가 됩니다. 관리자 화면(A-16)에서 하위 카테고리를 다른 곳으로 옮긴 뒤 이 파일을 다시 돌려 주세요.';
    end if;
end $$;

update category set name = '강원도' where id = 14 and name = '강원';
insert into category (parent_id, name, display_order, visible)
select 1, '남부', 5, true
where not exists (select 1 from category where parent_id = 1 and name = '남부');
update category set parent_id = 1, display_order = 6 where id = 3 and parent_id is null and name = '체험';

-- ── 요트 체험(상품 2)의 출발건 (erd.md 3.5) ──
-- 체험은 시간 회차 없이 날짜로 예약한다. 02가 날짜마다 만든 세 회차(10:00·14:00·16:30) 가운데 오후 두 회차를 정리한다.
-- 02의 예시 출발건만 고른다: 번호 = 2 × 10,000,000 + 출발일(YYMMDD) × 10 + 회차(1 = 14:00, 2 = 16:30), 출발 요일 일·금·토.
-- edited: 02가 넣은 값(아래)과 칸·상태·가격이 하나라도 다르면 관리자가 고친 회차로 본다.
-- 상태는 02와 같은 해시로 다시 셈한다(02 「출발건」의 만드는 규칙 — 예약마감·출발확정·모객중).
create or replace function pg_temp.seed_fnv1a(input text) returns bigint
language plpgsql immutable as $$
declare
    h bigint := 2166136261;
begin
    for i in 1..length(input) loop
        h := ((h # ascii(substr(input, i, 1))) * 16777619) % 4294967296;
    end loop;
    return h;
end;
$$;

create temporary table sample_afternoon on commit drop as
select d.id,
       exists (select 1 from reservation r where r.departure_id = d.id) as reserved,
       not (d.return_date = d.departure_date
            and d.departure_place is not distinct from '전곡항 마리나'
            and d.flight_info is null
            and d.min_pax = 2
            and d.max_pax is not distinct from 12
            and d.booking_deadline is null
            and d.departure_code is null
            and d.admin_note is null
            and d.naver_quota = 0
            and d.status = (select case when (h / 256) % 11 = 0 then 'CLOSED'
                                        when (h % 13) * 2 >= 12 then 'GUARANTEED'
                                        else 'OPEN' end
                            from (select pg_temp.seed_fnv1a('2:' || to_char(d.departure_date, 'YYYY-MM-DD') || ':' || d.id % 10) as h) seed)
            and array(select p.age_type || ':' || p.price || ':' || coalesce(p.age_rule_text, '') || ':' || coalesce(p.list_price::text, '')
                      from departure_price p where p.departure_id = d.id order by p.age_type)
                = array['ADULT:45000:만 13세 이상:', 'CHILD:35000:만 7세 이상 13세 미만:']) as edited
from travel_departure d
where d.product_id = 2
  and d.id % 10 in (1, 2)
  and d.id = 2 * 10000000 + to_char(d.departure_date, 'YYMMDD')::bigint * 10 + d.id % 10
  and d.start_time = case d.id % 10 when 1 then time '14:00' else time '16:30' end
  and extract(dow from d.departure_date)::integer in (0, 5, 6);

-- 예약이 없는데 관리자가 고친 오후 예시 회차가 있으면 지우지 않고 멈춘다. 고친 값을 잃지 않게 한다.
do $$
declare
    edited_ids text;
begin
    select string_agg(id::text, ', ' order by id) into edited_ids from sample_afternoon where edited and not reserved;
    if edited_ids is not null then
        raise exception '관리자가 고친 요트 오후 예시 출발건(%)이 있어 지우지 않고 멈춥니다. 계속 쓸 출발건이면 그대로 두고, 필요 없으면 지운 뒤 이 파일을 다시 돌려 주세요.', edited_ids;
    end if;
end $$;

-- 예약이 없는 오후 예시 회차는 가격과 함께 지운다.
delete from departure_price where departure_id in (select id from sample_afternoon where not reserved);
delete from travel_departure where id in (select id from sample_afternoon where not reserved);

-- 로컬에서 신청해 본 예약이 있는 오후 예시 회차는 예약·가격을 그대로 두고 새 신청만 막는다(예약마감).
update travel_departure set status = 'CLOSED'
where id in (select id from sample_afternoon where reserved)
  and status in ('OPEN', 'GUARANTEED');

-- ── 요트 체험 안내 문구 (erd.md 3.2·3.4) ──
-- 02의 예시 문구 그대로일 때만 날짜로 예약하는 안내로 바꾼다.
update travel_product
set highlights_html = '<ul><li>하루 한 번, 12명 정원의 세일링 요트</li><li>선장님이 들려주는 서해 이야기</li></ul>'
where id = 2
  and highlights_html = '<ul><li>회차별 12명 정원의 세일링 요트</li><li>선장님이 들려주는 서해 이야기</li></ul>';
update travel_product
set detail_html = '<p>전곡항 마리나에서 출발해 누에섬 앞바다까지 다녀오는 요트 체험입니다. 날짜를 골라 신청합니다.</p>'
where id = 2
  and detail_html = '<p>전곡항 마리나에서 출발해 누에섬 앞바다까지 다녀오는 요트 체험입니다. 회차를 골라 신청합니다.</p>';
update product_itinerary
set content_html = '<p>요트 승선 1시간 30분. 오전 10시에 전곡항 마리나에서 출발합니다.</p>'
where id = 201
  and content_html = '<p>요트 승선 1시간 30분. 시작 시각은 회차마다 다릅니다.</p>';

commit;
