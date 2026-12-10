-- 관리자 예약 목록(A-30)의 검색·상태·신청일 필터에 쓸 가상 예약 두 건.
-- 02에서 이미 예약 인원을 채운 출발건의 성인 두 명을 사용한다.
do $$
declare
    departure record;
    sample record;
    today_kst date := (now() at time zone 'Asia/Seoul')::date;
    seed_day date;
    agreement_count integer;
    applied_at timestamptz;
    confirmed timestamptz;
    admin_id bigint;
    new_id bigint;
begin
    -- 02의 제부도 예시 출발건 중 아직 예약 행과 연결되지 않은 좌석을 쓴다.
    select d.id, d.product_id, d.departure_date, p.price, product.deposit_amount into strict departure
    from travel_departure d
    join travel_product product on product.id = d.product_id
    join departure_price p on p.departure_id = d.id and p.age_type = 'ADULT'
    where product.product_code = 'HS-001' and d.reserved_pax >= 2
      and d.id = d.product_id * 10000000 + to_char(d.departure_date, 'YYMMDD')::bigint * 10
      and d.status in ('OPEN', 'GUARANTEED')
      and not exists (select 1 from reservation r where r.departure_id = d.id)
    order by (d.departure_date < today_kst + 4), abs(d.departure_date - (today_kst + 7)), d.id
    limit 1;

    -- 오래된 개발 DB에서도 신청·입금 기한이 출발 전이 되도록 한다.
    seed_day := least(today_kst, departure.departure_date - 4);
    select id into strict admin_id from admin_user where login_id = 'admin';

    for sample in
        select * from (values
            ('TEST2A', '예시접수', '01000000021', 'request@example.invalid', 'REQUESTED', 0),
            ('TEST2B', '예시확정', '01000000022', 'confirm@example.invalid', 'CONFIRMED', 1)
        ) as rows(suffix, name, phone, email, status, days_ago)
    loop
        applied_at := (seed_day - sample.days_ago)::timestamp at time zone 'Asia/Seoul';
        confirmed := case when sample.status = 'CONFIRMED' then applied_at + interval '1 hour' end;

        insert into reservation (
            reservation_no, departure_id, product_id, channel, payment_plan, booker_name, booker_phone,
            booker_email, pax_adult, pax_child, pax_infant, total_amount, deposit_amount, deposit_due_at,
            status, payment_status, requested_at, confirmed_at, created_at, updated_at, updated_by
        ) values (
            'IE-' || to_char(seed_day - sample.days_ago, 'YYMMDD') || '-' || sample.suffix,
            departure.id, departure.product_id, 'WEB', 'FULL', sample.name, sample.phone,
            sample.email, 1, 0, 0, departure.price, least(departure.price, departure.deposit_amount),
            (seed_day - sample.days_ago + 2 + time '23:59:59') at time zone 'Asia/Seoul',
            sample.status, 'UNPAID', applied_at, confirmed, applied_at, coalesce(confirmed, applied_at),
            case when confirmed is not null then admin_id end
        ) returning id into new_id;

        insert into reservation_traveler (
            reservation_id, age_type, name, birth_date, gender, phone, email, price, created_at, updated_at
        ) values (
            new_id, 'ADULT', sample.name, date '1990-01-01', 'FEMALE', sample.phone, sample.email,
            departure.price, applied_at, applied_at
        );

        -- 04에서 넣은 국내 상품의 필수 약관 세 종류.
        insert into terms_agreement (reservation_id, terms_id, agreed_at, created_at)
        select new_id, t.id, applied_at, applied_at
        from (
            select distinct on (terms_type) id, terms_type from terms
            where terms_type in ('SERVICE', 'DOMESTIC_TRAVEL', 'PRIVACY_CONSENT')
              and effective_at <= applied_at
            order by terms_type, effective_at desc, id desc
        ) t;
        get diagnostics agreement_count = row_count;
        if agreement_count <> 3 then
            raise exception '예시 예약 신청일(%)에 시행 중인 국내 필수 약관 세 종류가 필요합니다.', applied_at;
        end if;

        insert into reservation_status_history (reservation_id, field, to_value, changed_by_type, created_at)
        values (new_id, 'STATUS', 'REQUESTED', 'CUSTOMER', applied_at);

        if confirmed is not null then
            insert into reservation_status_history (
                reservation_id, field, from_value, to_value, changed_by_type, changed_by_id, created_at
            ) values (new_id, 'STATUS', 'REQUESTED', 'CONFIRMED', 'ADMIN', admin_id, confirmed);
        end if;
    end loop;
end;
$$;
