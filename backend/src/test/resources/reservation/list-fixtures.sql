-- 날짜 경계, 같은 신청 시각, 여러 경로가 포함된 관리자 목록 데이터.
insert into reservation (id, reservation_no, departure_id, product_id, channel, payment_plan,
                         booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant,
                         total_amount, deposit_amount, deposit_due_at, status, payment_status, requested_at)
values
    (7101, 'IE-261201-TESTAA', 1011, 101, 'WEB', 'FULL', 'Sample 김', '01012345678', 'list@example.test',
     2, 0, 1, 1028000, 200000, '2026-12-03 23:59:59+09', 'REQUESTED', 'UNPAID', '2026-12-01 00:00:00+09'),
    (7102, 'IE-261201-TESTBB', 1051, 105, 'PHONE', 'FULL', 'Sample 박', '0113451234', 'list@example.test',
     1, 0, 0, 330000, 100000, '2026-12-03 23:59:59+09', 'CONFIRMED', 'DEPOSIT_PAID', '2026-12-01 23:59:59+09'),
    (7103, 'IE-261201-TESTCC', 1011, 101, 'EMAIL', 'FULL', '가짜_예약', '01099998888', 'list@example.test',
     1, 0, 0, 450000, 100000, '2026-12-03 23:59:59+09', 'CANCEL_REQUESTED', 'PAID', '2026-12-01 23:59:59+09'),
    (7104, 'IE-261202-TESTDD', 1011, 101, 'KAKAO', 'FULL', '경계 뒤', '01078901234', 'list@example.test',
     1, 0, 0, 450000, 100000, '2026-12-03 23:59:59+09', 'CANCELLED', 'UNPAID', '2026-12-02 00:00:00+09'),
    (7105, 'IE-261130-TESTEE', 1011, 101, 'WEB', 'FULL', '경계 앞', '01012345677', 'list@example.test',
     1, 0, 0, 450000, 100000, '2026-12-03 23:59:59+09', 'REQUESTED', 'UNPAID', '2026-11-30 23:59:59+09');
