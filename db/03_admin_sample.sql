-- 관리자 계정의 개발용 예시. DB 컨테이너를 처음 만들 때 03_admin_account.sql 다음에 한 번 돈다.
--
-- - 파일 이름이 _sample.sql 로 끝나므로 시험 DB(Testcontainers)에는 넣지 않는다. 시험은 자기 데이터(src/test/resources)로 돈다.
--   빈 DB에 스크립트가 모두 도는지 보는 DbScriptsTest만 예시까지 돌린다.
-- - 운영·시연 서버의 DB에는 넣지 않는다. 아래 비밀번호가 공개 저장소에 있어 누구나 이 계정으로 로그인할 수 있다.
-- - 서버는 아직 이 표로 로그인하지 않는다(.env 의 개발용 계정 DEV_ADMIN_… 로 로그인한다). 이 표로 로그인하게 바꾸면 이 계정을 쓴다.
-- - 아이디 admin, 비밀번호 dev-admin-1234. 각자 로컬 DB에서 바로 쓰게 비밀번호 바꾸기를 요구하지 않는다(password_change_required 거짓).
--   해시는 서버와 같은 BCryptPasswordEncoder(강도 10)로 만들었다.
insert into admin_user (id, login_id, password_hash, name, role, status, password_change_required) values
    (1, 'admin', '$2a$10$4TGM8/u5j90pPF.0DX42HOTfQ5RScV.Z5ROI49mU0gp.b6SSQHXE2', '개발 관리자', 'SUPER', 'ACTIVE', false);

-- 번호를 정해 넣었으므로, 화면에서 새 계정을 만들 때 번호가 겹치지 않게 다음 번호를 맞춘다.
select setval(pg_get_serial_sequence('admin_user', 'id'), (select coalesce(max(id), 1) from admin_user));
