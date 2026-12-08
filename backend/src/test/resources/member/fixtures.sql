-- 시험용 관리자(이슈 #47 6). 비밀번호는 모두 test-password(AdminLogin.PASSWORD)를 BCrypt(강도 10)로 해시한 값이다.
-- 번호는 앱이 새로 만드는 번호와 겹치지 않게 9001부터 정해 넣는다. 정리는 cleanup.sql.
-- 다른 영역 시험이 작성자 칸에 이 번호를 넣으면, 그 시험의 정리 SQL이 자기 행을 먼저 지운다.
-- 임시 비밀번호 계정(9004)의 기간은 시험 시계의 처음 시각(FixedClockConfig.NOW, 2026-12-01 12:00 한국 시간)부터 24시간 뒤다.
-- 이 계정으로 로그인하는 시험은 시험 시계(FixedClockConfig·MovableClockConfig)를 쓴다 — 실제 시계로는 기간이 지나 로그인되지 않는다.
insert into admin_user (id, login_id, password_hash, name, role, status, password_change_required, temporary_password_expires_at) values
    (9001, 'test-super', '$2a$10$7t.2e8kUo/zP1mgjSEmmAODUwuy5KzCE3ReWJCsns7hcezbuPTmLO', '시험 관리자', 'SUPER', 'ACTIVE', false, null),
    (9002, 'test-super2', '$2a$10$7t.2e8kUo/zP1mgjSEmmAODUwuy5KzCE3ReWJCsns7hcezbuPTmLO', '시험 관리자 둘', 'SUPER', 'ACTIVE', false, null),
    (9003, 'test-disabled', '$2a$10$7t.2e8kUo/zP1mgjSEmmAODUwuy5KzCE3ReWJCsns7hcezbuPTmLO', '사용 중지', 'SUPER', 'DISABLED', false, null),
    (9004, 'test-temp', '$2a$10$7t.2e8kUo/zP1mgjSEmmAODUwuy5KzCE3ReWJCsns7hcezbuPTmLO', '임시 비밀번호', 'SUPER', 'ACTIVE', true, '2026-12-02 12:00:00+09'),
    (9005, 'test-product', '$2a$10$7t.2e8kUo/zP1mgjSEmmAODUwuy5KzCE3ReWJCsns7hcezbuPTmLO', '상품 역할', 'PRODUCT', 'ACTIVE', false, null);
