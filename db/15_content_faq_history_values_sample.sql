-- 로컬 개발용 가짜 FAQ·회사 연혁. 15_content_faq_history_table.sql 뒤에 실행한다.
-- *_sample.sql 파일은 일반 시험 DB 및 운영 DB에 넣지 않는다.
-- id는 넣지 않는다 — 직접 넣으면 자동 번호가 따라오지 않아 관리자가 새로 등록할 때 번호가 겹친다.
begin;

insert into faq (category, question, answer_html, display_order, visible) values
    ('예약·결제', '(예시) 신청하면 바로 예약이 확정되나요?', '<p>(예시 글) 신청 뒤 담당자가 확인하고 확정해 드립니다.</p>', 1, true),
    ('예약·결제', '(예시) 예약금만 먼저 낼 수 있나요?', '<p>(예시 글) 상품마다 예약금 규칙이 있습니다. 신청서에서 결제 방식을 고릅니다.</p>', 2, true),
    ('취소·환불', '(예시) 취소 수수료는 어떻게 되나요?', '<p>(예시 글) 상품 상세의 취소 규정에 따릅니다.</p>', 3, true),
    ('취소·환불', '(예시) 숨긴 FAQ', '<p>(예시 글) 고객에게 보이지 않아야 하는 FAQ입니다.</p>', 4, false);

-- 최근 것 먼저(erd.md 3.19 [가정]). 2025년 줄은 월이 없는 그 해의 일이다.
insert into company_history (year, month, content, display_order) values
    (2026, 11, '(예시) 홈페이지 오픈', 1),
    (2026, 3, '(예시) 첫 상품 판매 시작', 2),
    (2025, null, '(예시) 회사 설립', 3);

commit;
