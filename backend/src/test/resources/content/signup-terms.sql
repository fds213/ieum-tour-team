-- 가입용 종류 제약 변경이 병합되기 전에도 시험 트랜잭션 안에서 가입용 판을 준비한다.
alter table terms drop constraint if exists terms_type_valid;

insert into terms (terms_type, title, version, content_html, effective_at) values
    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 이전 판',
     '<p>이전 동의</p>', '2026-11-01 00:00:00+09'),
    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 첫 시행 판',
     '<p>첫 동의</p>', '2026-12-01 12:00:00+09'),
    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 같은 시각의 최신 판',
     '<p>가입에 사용하는 동의</p>', '2026-12-01 12:00:00+09'),
    ('SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 동의', '시험 미래 판',
     '<p>미래 동의</p>', '2026-12-02 00:00:00+09');
