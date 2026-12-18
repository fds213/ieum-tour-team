-- 자체 가입 회원의 이메일·비밀번호 해시와 로그인 잠금, 회원 세션의 판 번호 (#468, docs/erd.md 3.22, docs/api/member.md 3.6)
-- 기존 소셜 회원은 이메일과 해시를 비운 채 그대로 쓴다.
begin;

alter table member
    -- BCrypt 해시(60자). 꼴 검사는 관리자 계정(03)과 같다.
    add column password_hash varchar(100)
        check (password_hash ~ '^\$2[aby]\$(0[4-9]|[12][0-9]|3[01])\$[./0-9A-Za-z]{53}$'),
    -- 로그인 비밀번호를 연속으로 틀린 횟수와 잠금이 풀리는 시각. 재설정 요청은 세지 않는다.
    add column failed_login_count integer not null default 0 check (failed_login_count >= 0),
    add column locked_until timestamptz,
    -- 비밀번호를 재설정하면 1 올린다. 세션이 가진 번호와 다르면 그 세션을 끝낸다.
    add column session_version integer not null default 0 check (session_version >= 0),
    add constraint member_email_unique unique (email),
    -- 서버가 공백을 지우고 소문자로 바꾼 영문·숫자·기호만 받는다.
    add constraint member_email_normalized check (email !~ '[^!-~]' and email !~ '[A-Z]' and email like '_%@_%'),
    add constraint member_local_account check ((email is null) = (password_hash is null));

commit;
