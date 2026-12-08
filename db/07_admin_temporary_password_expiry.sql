-- 관리자 임시 비밀번호의 만료 시각 (docs/erd.md 3.21, docs/api/member.md 1.4 — 이슈 #170)
-- 03의 admin_user에 칸을 더한다. main에 들어간 03은 고치지 않는다(AGENTS.md 「DB」).
begin;

-- 임시 비밀번호(계정 추가·비밀번호 초기화)를 로그인에 쓸 수 있는 마지막 시각. 서버가 만든 때부터 24시간 뒤로 넣고,
-- 자기 비밀번호를 바꾸면 비운다. 이 시각이 되면(같거나 지나면) 맞는 임시 비밀번호로도 로그인 실패다.
-- password_change_required가 참인데 이 칸이 비었으면 지난 것으로 본다 — DB를 직접 고쳐 초기화할 때 이 칸을 빠뜨려도
-- 기간 없는 임시 비밀번호가 생기지 않게(그 계정은 로그인하지 못하니 바로 드러난다). 거짓이면 이 칸은 보지 않는다.
alter table admin_user
    add column temporary_password_expires_at timestamptz;

-- 이미 임시 비밀번호인 계정은 이 스크립트를 돌린 때부터 24시간을 준다. 비워 두면 위 규칙대로 바로 로그인할 수 없다.
update admin_user
    set temporary_password_expires_at = now() + interval '24 hours'
    where password_change_required;

commit;
