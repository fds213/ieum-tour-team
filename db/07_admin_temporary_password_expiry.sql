-- 관리자 임시 비밀번호의 만료 시각 (docs/erd.md 3.21, docs/api/member.md 1.4 — 이슈 #170)
-- 03의 admin_user에 칸을 더한다. main에 들어간 03은 고치지 않는다(AGENTS.md 「DB」).
begin;

-- 임시 비밀번호(계정 추가·비밀번호 초기화)를 로그인에 쓸 수 있는 마지막 시각. 서버가 만든 때부터 24시간 뒤로 넣고,
-- 자기 비밀번호를 바꾸면 비운다. 이 시각이 되면(같거나 지나면) 맞는 임시 비밀번호로도 로그인 실패다.
-- password_change_required가 참인데 이 칸이 비었으면 지난 것으로 본다 — DB를 직접 고쳐 넣은 행이 이 칸을 빠뜨려도
-- 기간 없는 임시 비밀번호가 생기지 않게. 거짓이면 이 칸은 보지 않는다.
-- 이 칸이 생기기 전에 만든 임시 비밀번호는 언제 만들었는지 알 수 없어 채우지 않는다(비어 있으니 지난 것 — 다시 초기화한다).
alter table admin_user
    add column temporary_password_expires_at timestamptz;

commit;
