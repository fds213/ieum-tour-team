-- 가입용 개인정보 동의와 예약용 개인정보 동의의 시행 판을 따로 관리한다(#468, docs/erd.md 3.15).
begin;

alter table terms
    drop constraint terms_type_valid,
    add constraint terms_type_valid check (terms_type in (
        'SERVICE', 'OVERSEAS_TRAVEL', 'DOMESTIC_TRAVEL', 'DISPUTE_RESOLUTION',
        'PRIVACY_POLICY', 'PRIVACY_CONSENT', 'MARKETING', 'SIGNUP_PRIVACY_CONSENT'
    ));

commit;
