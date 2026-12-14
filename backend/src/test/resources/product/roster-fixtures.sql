-- A-23 출발건 명단·예약 목록 시험 데이터. product/fixtures.sql 뒤에 넣는다. 정리는 product/cleanup.sql(cascade).
-- 출발건 1019: 활성 예약 셋(확정·신청·취소요청), 취소완료·예약불가 하나씩. 8001과 8005는 신청 시각이 같다(번호 순).
-- 출발건 1015: 다른 출발건의 예약(섞이면 안 된다). 출발건 1013: 예약 없음.
insert into reservation (id, reservation_no, departure_id, product_id, channel, payment_plan,
                         booker_name, booker_phone, booker_email, pax_adult, pax_child, pax_infant,
                         total_amount, deposit_amount, deposit_due_at, status, payment_status, requested_at)
values
    (8001, 'IE-261124-ROSTA1', 1019, 101, 'WEB', 'FULL', '김이음', '01012345678', 'roster@example.test',
     2, 0, 0, 978000, 200000, '2026-12-02 23:59:59+09', 'CONFIRMED', 'DEPOSIT_PAID', '2026-11-24 10:00:12+09'),
    (8002, 'IE-261125-ROSTA2', 1019, 101, 'WEB', 'FULL', '박여행', '01011111234', 'roster@example.test',
     1, 0, 0, 489000, 100000, '2026-12-02 23:59:59+09', 'CANCELLED', 'REFUNDED', '2026-11-25 09:12:40+09'),
    (8003, 'IE-261126-ROSTA3', 1019, 101, 'PHONE', 'FULL', '이바다', '0102229012', 'roster@example.test',
     1, 1, 0, 948000, 200000, '2026-12-02 23:59:59+09', 'REQUESTED', 'UNPAID', '2026-11-26 14:30:05+09'),
    (8004, 'IE-261127-ROSTA4', 1019, 101, 'WEB', 'FULL', '최거절', '01033334444', 'roster@example.test',
     1, 0, 0, 300000, 100000, '2026-12-02 23:59:59+09', 'REJECTED', 'UNPAID', '2026-11-27 08:00:00+09'),
    (8005, 'IE-261124-ROSTA5', 1019, 101, 'WEB', 'FULL', '정요청', '01055556666', 'roster@example.test',
     1, 0, 0, 100000, 100000, '2026-12-02 23:59:59+09', 'CANCEL_REQUESTED', 'PAID', '2026-11-24 10:00:12+09'),
    (8006, 'IE-261128-ROSTA6', 1015, 101, 'WEB', 'FULL', '다른출발', '01077778888', 'roster@example.test',
     1, 0, 0, 489000, 100000, '2026-12-02 23:59:59+09', 'CONFIRMED', 'UNPAID', '2026-11-28 08:00:00+09');

insert into reservation_traveler (id, reservation_id, age_type, name, birth_date, gender, phone, email, price) values
    (8101, 8001, 'ADULT', '김이음', '1990-03-01', 'FEMALE', '01012345678', 'roster@example.test', 489000),
    (8102, 8001, 'ADULT', '김하늘', '1988-07-15', 'MALE', '01012345679', 'roster@example.test', 489000),
    (8103, 8002, 'ADULT', '박여행', '1979-01-02', 'MALE', '01011111234', 'roster@example.test', 489000),
    (8104, 8003, 'ADULT', '이바다', '1985-11-20', 'MALE', '0102229012', 'roster@example.test', 489000),
    (8105, 8003, 'CHILD', '이솔', '2018-05-05', 'FEMALE', '0102229012', 'roster@example.test', 459000),
    (8106, 8004, 'ADULT', '최거절', '1991-09-09', 'FEMALE', '01033334444', 'roster@example.test', 300000),
    (8107, 8005, 'ADULT', '정요청', '1995-12-12', 'MALE', '01055556666', 'roster@example.test', 100000),
    (8108, 8006, 'ADULT', '다른출발', '1992-02-02', 'MALE', '01077778888', 'roster@example.test', 489000);
