-- 상품 시험 데이터와 예약·약관 동의 기록을 정리한 뒤 실행한다.
delete from terms where id in (4101, 4102, 4103);
delete from site_setting where setting_key = 'unpaid_release_days';
