-- FixedClockConfig의 2026-12-01 12:00(+09)을 기준으로 시행 중인 7종과 이전·미래 판을 준비한다.
insert into terms (terms_type, title, version, content_html, effective_at) values
    ('SERVICE', '이용약관', '시험 이전 판', '<p>(예시 글) 이전 판</p>', '2026-11-01 00:00:00+09'),
    ('SERVICE', '이용약관', '시험 현재 판', '<p>(예시 글) 현재 판</p>', '2026-12-01 12:00:00+09'),
    ('SERVICE', '이용약관', '시험 미래 판', '<p>(예시 글) 미래 판</p>', '2026-12-02 00:00:00+09'),
    ('OVERSEAS_TRAVEL', '국외여행 표준약관', '시험 현재 판', '<p>(예시 글) 국외여행</p>', '2026-11-01 00:00:00+09'),
    ('DOMESTIC_TRAVEL', '국내여행 표준약관', '시험 현재 판', '<p>(예시 글) 국내여행</p>', '2026-11-01 00:00:00+09'),
    ('DISPUTE_RESOLUTION', '소비자분쟁해결기준', '시험 현재 판', '<p>(예시 글) 분쟁해결</p>', '2026-11-01 00:00:00+09'),
    ('PRIVACY_POLICY', '개인정보처리방침', '시험 현재 판', '<p>(예시 글) 처리방침</p>', '2026-11-01 00:00:00+09'),
    ('PRIVACY_CONSENT', '개인정보 수집·이용 동의', '시험 현재 판', '<p>(예시 글) 개인정보 동의</p>', '2026-11-01 00:00:00+09'),
    ('MARKETING', '마케팅 정보 수신 동의', '시험 현재 판', '<p>(예시 글) 선택 동의</p>', '2026-11-01 00:00:00+09');

insert into site_setting (setting_key, setting_value) values
    ('company_name', '시험 여행사'),
    ('mail_order_business_no', null),
    ('bank_name', '시험 은행'),
    ('bank_account_no', '000-0000-0000-00'),
    ('bank_account_holder', '시험 여행사'),
    ('related_links', '[]'),
    ('sns_links', '[]'),
    ('unpaid_release_days', '2'),
    ('infant_occupies_seat', 'true');
