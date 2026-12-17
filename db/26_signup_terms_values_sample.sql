-- 로컬 개발용 가짜 약관. 26_signup_terms_type.sql 뒤에 실행한다.
-- 가짜 계정으로만 시험한다. 실제 개인정보를 받는 DB에는 이 예시를 넣지 않는다.
-- 이미 가입용 판을 등록한 곳에서는 예시를 추가하지 않는다.
insert into terms (terms_type, title, version, content_html, effective_at)
select 'SIGNUP_PRIVACY_CONSENT', '가입용 개인정보 수집·이용 동의', '2026-12-01 예시 판',
       '<p>(예시 글) 회원 식별과 연락을 위해 이름과 휴대폰 번호를 받습니다.</p>'
       '<p>소셜 가입은 로그인 제공자와 사용자 번호로 계정을 구분합니다.</p>'
       '<p>자체 가입에서만 이메일을 받아 계정 식별·로그인·비밀번호 찾기에 씁니다. '
       '인증을 위해 비밀번호 해시를 저장하고, 비밀번호를 재설정할 때는 가입 때 받은 휴대폰 번호와 대조합니다.</p>',
       '2026-12-01 00:00:00+09'
where not exists (select 1 from terms where terms_type = 'SIGNUP_PRIVACY_CONSENT');
