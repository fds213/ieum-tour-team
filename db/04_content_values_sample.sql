-- 로컬 개발용 가짜 데이터. 04_content_tables.sql 뒤에 실행한다.
-- *_sample.sql 파일은 일반 시험 DB 및 운영 DB에 넣지 않는다.
begin;

-- 가짜 데이터 화면과 같은 약관 번호를 쓴다(frontend/src/mocks/content.js).
insert into terms (id, terms_type, title, version, content_html, effective_at) values
    (1, 'SERVICE', '이용약관', '2026-11-01 판',
        '<p>(예시 글) 이용약관 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09'),
    (2, 'OVERSEAS_TRAVEL', '국외여행 표준약관', '2026-11-01 판',
        '<p>(예시 글) 국외여행 표준약관 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09'),
    (3, 'DOMESTIC_TRAVEL', '국내여행 표준약관', '2026-11-01 판',
        '<p>(예시 글) 국내여행 표준약관 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09'),
    (4, 'DISPUTE_RESOLUTION', '소비자분쟁해결기준', '2026-11-01 판',
        '<p>(예시 글) 소비자분쟁해결기준 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09'),
    (5, 'PRIVACY_POLICY', '개인정보처리방침', '2026-11-01 판',
        '<p>(예시 글) 개인정보처리방침 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09'),
    (6, 'PRIVACY_CONSENT', '개인정보 수집·이용 동의', '2026-11-01 판',
        '<p>(예시 글) 개인정보 수집·이용 동의 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09'),
    (7, 'MARKETING', '마케팅 정보 수신 동의', '2026-11-01 판',
        '<p>(예시 글) 마케팅 정보 수신 선택 동의 화면 확인용입니다.</p>', '2026-11-01 00:00:00+09');

select setval(pg_get_serial_sequence('terms', 'id'), (select max(id) from terms));

insert into site_setting (setting_key, setting_value) values
    ('company_name', '이음여행(예시)'),
    ('ceo_name', '홍길동'),
    ('business_no', '123-45-67890'),
    ('tourism_business_no', '제2026-000001호'),
    ('mail_order_business_no', null),
    ('guarantee_insurance', '(예시 보증보험 안내)'),
    ('address', '(예시 주소)'),
    ('phone', '031-000-0000'),
    ('email', 'help@example.com'),
    ('business_hours', '평일 09:00–18:00'),
    ('logo_url', null),
    ('bank_name', '예시은행'),
    ('bank_account_no', '000-0000-0000-00'),
    ('bank_account_holder', '이음여행(예시)'),
    ('kakao_channel_url', null),
    ('company_intro_html', '<p>(예시 글) 회사 소개입니다.</p>'),
    ('city_tour_url', 'https://example.com/citytour'),
    ('related_links', '[]'),
    ('sns_links', '[]'),
    ('unpaid_release_days', '2'),
    ('infant_occupies_seat', 'true');

commit;
