-- A-30~32 개발용 예약 50건. 기존 로컬 DB에서는 앞선 표와 예시를 적용한 뒤 이 파일만 실행한다.
-- 14번의 두 건은 그대로 둔다. 같은 예약자 휴대폰이 있거나 예약할 예시 출발건이 없으면 건너뛴다.
do $$
declare
    sample record;
    dep record;
    admin_id bigint;
    domestic_limit bigint;
    applied_at timestamptz;
    seed_day date;
    changed_at timestamptz;
    paid_at_time timestamptz;
    new_id bigint;
    new_no text;
    mobile text;
    adults integer;
    agreement_count integer;
    given_names text[] := array['다빈','민후','연우','은유','태리','재하','유담','현서','도연','시온','주하','아윤'];
begin
    -- 같은 파일을 동시에 열어도 한 번만 넣는다. 로컬 예시 관리자가 없는 DB에는 넣지 않는다.
    select id into admin_id from admin_user where login_id = 'admin' for update;
    if not found then
        raise notice '03번 예시 관리자가 없어 예시 예약을 넣지 않았습니다.';
        return;
    end if;

    -- 02번이 한 번에 만든 출발건의 생성 시각을 신청 기준으로 쓴다. 나중에 실행해도 같은 일정이다.
    select min(d.created_at) into applied_at from travel_departure d
    where d.id = d.product_id * 10000000 + to_char(d.departure_date, 'YYMMDD')::bigint * 10
      and d.created_by is null;
    if applied_at is null then
        raise notice '02번 예시 출발건이 없어 예시 예약을 넣지 않았습니다.';
        return;
    end if;
    seed_day := (applied_at at time zone 'Asia/Seoul')::date;
    select nullif(trim(setting_value), '')::bigint into domestic_limit from site_setting
    where setting_key = 'domestic_full_payment_limit_amount';

    -- i는 0부터 시작한다. 번호·동행자·생년월일은 이 순서로 정한다.
    for sample in
        select * from (values
            (0, '윤서린', 'seorin.yoon@example.com', 'HS-001', 1, 0, 'FULL', 'REQUESTED', 'UNPAID', '집결 장소를 문자로 보내 주세요.'),
            (1, '강태오', 'taeo.kang@example.com', 'HS-002', 3, 1, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', null),
            (2, '배수빈', 'subin.bae@example.com', 'JJ-001', 4, 1, 'FULL', 'CANCELLED', 'UNPAID', '아이와 나란히 앉고 싶어요.'),
            (3, '오지훈', 'jihun.oh@example.com', 'JJ-002', 2, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (4, '문예린', 'yerin.moon@example.com', 'SE-001', 2, 0, 'FULL', 'REQUESTED', 'UNPAID', '출발 전 준비물을 알려 주세요.'),
            (5, '임건우', 'geonu.lim@example.com', 'GW-001', 3, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (6, '신다희', 'dahui.shin@example.com', 'JP-001', 1, 0, 'FULL', 'REQUESTED', 'UNPAID', '가능하면 앞쪽 좌석으로 부탁드려요.'),
            (7, '조현우', 'hyeonu.cho@example.com', 'VN-001', 2, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (8, '권나경', 'nagyeong.kwon@example.com', 'MN-001', 3, 0, 'FULL', 'CONFIRMED', 'PAID', '일정표를 이메일로 받을 수 있을까요?'),
            (9, '백시윤', 'siyun.baek@example.com', 'HS-001', 4, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (10, '유하진', 'hajin.yoo@example.com', 'HS-002', 1, 0, 'FULL', 'CONFIRMED', 'UNPAID', '식사에 해산물이 들어가는지 궁금합니다.'),
            (11, '홍민석', 'minseok.hong@example.com', 'JJ-001', 3, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (12, '서은채', 'eunchae.seo@example.com', 'JJ-002', 4, 0, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', '주차할 곳이 있는지 알려 주세요.'),
            (13, '장우진', 'ujin.jang@example.com', 'SE-001', 2, 1, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (14, '황가은', 'gaeun.hwang@example.com', 'GW-001', 2, 1, 'FULL', 'CONFIRMED', 'PAID', '아이도 참여할 수 있는 일정인지 알려 주세요.'),
            (15, '안재혁', 'jaehyeok.ahn@example.com', 'JP-001', 3, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (16, '송유림', 'yurim.song@example.com', 'VN-001', 1, 0, 'FULL', 'REQUESTED', 'UNPAID', '짐을 맡길 곳이 있을까요?'),
            (17, '고정민', 'jeongmin.ko@example.com', 'MN-001', 2, 0, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', null),
            (18, '노혜원', 'hyewon.no@example.com', 'HS-001', 3, 0, 'FULL', 'REQUESTED', 'UNPAID', '오후에 연락 주시면 감사하겠습니다.'),
            (19, '전준영', 'junyeong.jeon@example.com', 'HS-002', 4, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (20, '양채원', 'chaewon.yang@example.com', 'JJ-001', 1, 0, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', '걷는 시간이 얼마나 되는지 궁금해요.'),
            (21, '남시후', 'sihu.nam@example.com', 'JJ-002', 3, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (22, '진소율', 'soyul.jin@example.com', 'SE-001', 4, 1, 'FULL', 'CONFIRMED', 'UNPAID', '아이와 함께 쉬는 시간이 있으면 좋겠어요.'),
            (23, '하재윤', 'jaeyun.ha@example.com', 'GW-001', 2, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (24, '정해나', 'haena.jeong@example.com', 'JP-001', 2, 0, 'FULL', 'REQUESTED', 'UNPAID', '출발 전날 안내 문자 부탁드립니다.'),
            (25, '박태민', 'taemin.park@example.com', 'VN-001', 3, 1, 'DEPOSIT', 'CANCELLED', 'UNPAID', null),
            (26, '이여진', 'yeojin.lee@example.com', 'MN-001', 1, 0, 'FULL', 'REQUESTED', 'UNPAID', '가능하면 창가 쪽으로 부탁드려요.'),
            (27, '한주원', 'juwon.han@example.com', 'HS-001', 2, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (28, '김다경', 'dagyeong.kim@example.com', 'HS-002', 3, 0, 'FULL', 'REQUESTED', 'UNPAID', '채식 메뉴가 가능한지 궁금합니다.'),
            (29, '최승재', 'seungjae.choi@example.com', 'JJ-001', 4, 0, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', null),
            (30, '윤보람', 'boram.yoon@example.com', 'JJ-002', 1, 0, 'FULL', 'CONFIRMED', 'PAID', '도착 예정 시각을 알려 주세요.'),
            (31, '강동하', 'dongha.kang@example.com', 'SE-001', 3, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (32, '배예진', 'yejin.bae@example.com', 'GW-001', 4, 0, 'FULL', 'CONFIRMED', 'UNPAID', '집결 장소 근처 지하철역을 알려 주세요.'),
            (33, '오상민', 'sangmin.oh@example.com', 'JP-001', 2, 1, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', null),
            (34, '문지안', 'jian.moon@example.com', 'VN-001', 2, 1, 'FULL', 'REQUESTED', 'UNPAID', '아이 간식을 챙겨 가도 될까요?'),
            (35, '임준호', 'junho.lim@example.com', 'MN-001', 3, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null),
            (36, '신연수', 'yeonsu.shin@example.com', 'HS-001', 1, 0, 'FULL', 'REQUESTED', 'UNPAID', '일정이 바뀌면 문자 부탁드려요.'),
            (37, '조민규', 'mingyu.cho@example.com', 'HS-002', 2, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (38, '권서아', 'seoa.kwon@example.com', 'JJ-001', 3, 0, 'FULL', 'CONFIRMED', 'UNPAID', '전화는 오전에 부탁드립니다.'),
            (39, '백현준', 'hyeonjun.baek@example.com', 'JJ-002', 4, 0, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', null),
            (40, '유채린', 'chaerin.yoo@example.com', 'SE-001', 1, 0, 'FULL', 'CONFIRMED', 'UNPAID', '편한 운동화로 괜찮을까요?'),
            (41, '홍승현', 'seunghyeon.hong@example.com', 'GW-001', 3, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (42, '서유정', 'yujeong.seo@example.com', 'JP-001', 4, 1, 'FULL', 'CANCELLED', 'UNPAID', '아이와 같이 갈 때 준비할 게 있을까요?'),
            (43, '장인호', 'inho.jang@example.com', 'VN-001', 2, 0, 'DEPOSIT', 'REQUESTED', 'UNPAID', null),
            (44, '황수연', 'suyeon.hwang@example.com', 'MN-001', 2, 0, 'FULL', 'CONFIRMED', 'UNPAID', '짐 크기 제한이 있는지 알려 주세요.'),
            (45, '안지완', 'jiwan.ahn@example.com', 'HS-001', 3, 0, 'FULL', 'CONFIRMED', 'PAID', null),
            (46, '송하윤', 'hayun.song@example.com', 'HS-002', 1, 0, 'FULL', 'REQUESTED', 'UNPAID', '자세한 집결 위치를 알려 주세요.'),
            (47, '고윤재', 'yunjae.ko@example.com', 'JJ-001', 2, 1, 'DEPOSIT', 'CONFIRMED', 'DEPOSIT_PAID', null),
            (48, '노은솔', 'eunsol.no@example.com', 'JJ-002', 3, 0, 'FULL', 'REQUESTED', 'UNPAID', '준비물 목록은 메일로 부탁드려요.'),
            (49, '전태현', 'taehyeon.jeon@example.com', 'SE-001', 4, 0, 'DEPOSIT', 'CONFIRMED', 'UNPAID', null)
        ) as rows(i, name, email, code, pax, children, plan, status, payment_status, request)
        order by i
    loop
        mobile := '0100000' || (2001 + sample.i);
        continue when exists (select 1 from reservation where booker_phone = mobile);
        adults := sample.pax - sample.children;

        -- 02번의 첫 회차만 고른다. 16번에서 없앤 회차와 관리자가 등록·수정한 출발건은 쓰지 않는다.
        -- 가격·예약금·첫 입금 기한(신청일 + 2일, 늦어도 출발 전날)은 C-10과 같다.
        select d.id, p.id as product_id, p.region_type, a.price as adult_price, c.price as child_price,
               price.total, fee.deposit, due.first_day, due.balance_day
        into dep
        from travel_product p
        join travel_departure d on d.product_id = p.id
        join departure_price a on a.departure_id = d.id and a.age_type = 'ADULT'
        left join departure_price c on c.departure_id = d.id and c.age_type = 'CHILD'
        cross join lateral (select a.price * adults + coalesce(c.price, 0) * sample.children as total) price
        cross join lateral (
            select case p.deposit_type
                when 'RATE' then price.total * p.deposit_rate / 100
                when 'FIXED' then least(p.deposit_amount, a.price) * adults
                                + least(p.deposit_amount, c.price) * sample.children
            end as deposit
        ) fee
        cross join lateral (
            select least(seed_day + 2, d.departure_date - 1) as first_day,
                   d.departure_date - p.balance_due_days as balance_day
        ) due
        where p.product_code = sample.code and p.visible and p.status = 'ON_SALE'
          and d.id = p.id * 10000000 + to_char(d.departure_date, 'YYMMDD')::bigint * 10
          and d.created_by is null and d.updated_by is null
          and d.departure_date between seed_day + 1 and seed_day + 120
          and d.status in ('OPEN', 'GUARANTEED')
          and (d.booking_deadline is null or applied_at < d.booking_deadline)
          and (d.max_pax is null or d.max_pax - d.reserved_pax >= sample.pax)
          and (sample.children = 0 or c.price is not null)
          and price.total between 1 and 100000000000
          and (sample.plan = 'FULL' or (
              due.balance_day > due.first_day and fee.deposit > 0 and fee.deposit < price.total
              and (p.region_type = 'OVERSEAS' or domestic_limit is null or price.total > domestic_limit)
          ))
        -- 여러 출발건에 나눠 넣고, 목표 출발월(다음 달부터 네 달 순환)과 날짜에 가까운 순으로 고른다.
        order by exists (select 1 from reservation r where r.departure_id = d.id),
                 abs(d.departure_date - ((date_trunc('month', seed_day::timestamp)
                     + make_interval(months => 1 + sample.i % 4))::date + (sample.i + 1) * 7 % 28)),
                 d.id
        limit 1 for update of d;

        if not found then
            raise notice '조건에 맞는 예시 출발건이 없어 %번 예약을 건너뜁니다.', sample.i + 1;
            continue;
        end if;

        -- 출발건을 잠근 채로 이번에 새로 넣는 인원만 더한다. 취소는 좌석을 이미 돌려준 상태다.
        if sample.status <> 'CANCELLED' then
            update travel_departure set reserved_pax = reserved_pax + sample.pax, updated_at = now()
            where id = dep.id;
        end if;

        loop
            select 'IE-' || to_char(seed_day, 'YYMMDD') || '-' ||
                   string_agg(substr('23456789ABCDEFGHJKLMNPQRSTUVWXYZ', 1 + floor(random() * 32)::int, 1), '')
            into new_no from generate_series(1, 6);
            exit when not exists (select 1 from reservation where reservation_no = new_no);
        end loop;

        changed_at := case when sample.status <> 'REQUESTED' then least(now(), applied_at + interval '1 minute') end;
        paid_at_time := case when sample.payment_status <> 'UNPAID' then least(now(), applied_at + interval '2 minutes') end;
        insert into reservation (
            reservation_no, departure_id, product_id, channel, payment_plan, booker_name, booker_phone,
            booker_email, pax_adult, pax_child, pax_infant, total_amount, deposit_amount, deposit_due_at,
            balance_due_at, status, payment_status, customer_request, requested_at, confirmed_at,
            created_at, updated_at, updated_by
        ) values (
            new_no, dep.id, dep.product_id, 'WEB', sample.plan, sample.name, mobile,
            sample.email, adults, sample.children, 0, dep.total, dep.deposit,
            (dep.first_day + time '23:59:59') at time zone 'Asia/Seoul',
            case when sample.plan = 'DEPOSIT' then (dep.balance_day + time '23:59:59') at time zone 'Asia/Seoul' end,
            sample.status, sample.payment_status, sample.request, applied_at,
            case when sample.status = 'CONFIRMED' then changed_at end,
            applied_at, coalesce(paid_at_time, changed_at, applied_at), case when changed_at is not null then admin_id end
        ) returning id into new_id;

        -- 첫 여행자는 예약자다. 아동이 있는 열 건은 마지막 한 명이 아동이다.
        insert into reservation_traveler (
            reservation_id, age_type, name, birth_date, gender, phone, price, created_at, updated_at
        )
        select new_id, case when j < adults then 'ADULT' else 'CHILD' end,
               case when j = 0 then sample.name else left(sample.name, 1) || given_names[1 + (sample.i * 5 + j) % 12] end,
               make_date(case when j < adults then 1974 + (sample.i * 7 + j * 3) % 27 else 2018 + sample.i % 3 end,
                         1 + (sample.i * 5 + j) % 12, 1 + (sample.i * 11 + j * 7) % 28),
               case when (sample.i + j) % 2 = 0 then 'FEMALE' else 'MALE' end,
               mobile, case when j < adults then dep.adult_price else dep.child_price end, applied_at, applied_at
        from generate_series(0, sample.pax - 1) j order by j;

        insert into terms_agreement (reservation_id, terms_id, agreed_at, created_at)
        select new_id, t.id, applied_at, applied_at
        from (
            select distinct on (terms_type) id from terms
            where terms_type in ('SERVICE', 'PRIVACY_CONSENT', dep.region_type || '_TRAVEL')
              and effective_at <= applied_at
            order by terms_type, effective_at desc, id desc
        ) t;
        get diagnostics agreement_count = row_count;
        if agreement_count <> 3 then
            raise exception '예시 예약 신청일(%)에 시행 중인 % 필수 약관 세 종류가 필요합니다.', applied_at, dep.region_type;
        end if;

        insert into reservation_status_history (reservation_id, field, to_value, changed_by_type, created_at)
        values (new_id, 'STATUS', 'REQUESTED', 'CUSTOMER', applied_at);

        if changed_at is not null then
            insert into reservation_status_history (
                reservation_id, field, from_value, to_value, changed_by_type, changed_by_id, reason, created_at
            ) values (
                new_id, 'STATUS', 'REQUESTED', sample.status, 'ADMIN', admin_id,
                case when sample.status = 'CANCELLED' then '일정 변경으로 출발 전 취소' else '좌석과 출발 일정 확인 완료' end,
                changed_at
            );
        end if;

        if paid_at_time is not null then
            insert into payment (
                reservation_id, payment_type, method, amount, depositor_name, paid_at, request_id,
                recorded_by, created_by, updated_by, created_at, updated_at
            ) values (
                new_id, sample.plan, 'BANK_TRANSFER', case when sample.plan = 'DEPOSIT' then dep.deposit else dep.total end,
                sample.name, paid_at_time, gen_random_uuid(),
                admin_id, admin_id, admin_id, paid_at_time, paid_at_time
            );
            insert into reservation_status_history (
                reservation_id, field, from_value, to_value, changed_by_type, changed_by_id, created_at
            ) values (new_id, 'PAYMENT_STATUS', 'UNPAID', sample.payment_status, 'ADMIN', admin_id, paid_at_time);
        end if;
    end loop;
end;
$$;
