-- 개발용 예시 데이터: 예시 상품 10개(02_product_sample.sql)의 자리 채움 그림(.svg)을 실제 여행지 사진(.webp)으로 바꾼다.
-- - 사진은 서버가 내보내는 예시 파일이다(backend/src/main/resources/static/dev-images). 서버 포트 8080을 전제로 한다.
-- - 모두 생성 그림이다. 대표 사진(<상품>-0.webp)은 메인 화면의 frontend/public/home/a/card-XX.webp 와 같은 그림이고,
--   상세 사진(<상품>-1.webp·<상품>-2.webp)은 상품마다 2장씩 따로 만들었다.
-- - 02번이 넣은 예시 상품의 .svg 사진 행만 지우고 새로 넣는다. 관리자가 올린 사진(/files/…)은 건드리지 않는다.
-- - 이미 DB를 만들었으면 이 파일만 SQL 도구로 돌리면 된다. 두 번 돌려도 결과가 같다.

delete from product_image
where product_id between 1 and 10
  and (file_url like 'http://localhost:8080/dev-images/%.svg' or file_url like 'http://localhost:8080/dev-images/%.webp');

insert into product_image (product_id, image_type, file_url, alt_text, display_order) values
    (1, 'THUMBNAIL', 'http://localhost:8080/dev-images/1-0.webp', '제부도 바닷길', 0),
    (1, 'GALLERY', 'http://localhost:8080/dev-images/1-1.webp', '제부도 해안 데크길', 1),
    (1, 'GALLERY', 'http://localhost:8080/dev-images/1-2.webp', '궁평항 해넘이', 2),
    (2, 'THUMBNAIL', 'http://localhost:8080/dev-images/2-0.webp', '전곡항 요트', 0),
    (2, 'GALLERY', 'http://localhost:8080/dev-images/2-1.webp', '누에섬 앞바다', 1),
    (2, 'GALLERY', 'http://localhost:8080/dev-images/2-2.webp', '전곡항 요트 마리나', 2),
    (3, 'THUMBNAIL', 'http://localhost:8080/dev-images/3-0.webp', '다랑쉬오름 능선', 0),
    (3, 'GALLERY', 'http://localhost:8080/dev-images/3-1.webp', '우도 해안도로', 1),
    (3, 'GALLERY', 'http://localhost:8080/dev-images/3-2.webp', '성산일출봉', 2),
    (4, 'THUMBNAIL', 'http://localhost:8080/dev-images/4-0.webp', '외돌개', 0),
    (4, 'GALLERY', 'http://localhost:8080/dev-images/4-1.webp', '박수기정', 1),
    (4, 'GALLERY', 'http://localhost:8080/dev-images/4-2.webp', '올레 해안 숲길', 2),
    (5, 'THUMBNAIL', 'http://localhost:8080/dev-images/5-0.webp', '경복궁 근정전', 0),
    (5, 'GALLERY', 'http://localhost:8080/dev-images/5-1.webp', '북촌 한옥 골목', 1),
    (5, 'GALLERY', 'http://localhost:8080/dev-images/5-2.webp', '창덕궁 후원', 2),
    (6, 'THUMBNAIL', 'http://localhost:8080/dev-images/6-0.webp', '설악산 눈꽃', 0),
    (6, 'GALLERY', 'http://localhost:8080/dev-images/6-1.webp', '대포항', 1),
    (6, 'GALLERY', 'http://localhost:8080/dev-images/6-2.webp', '설악산 울산바위 설경', 2),
    (7, 'THUMBNAIL', 'http://localhost:8080/dev-images/7-0.webp', '도톤보리', 0),
    (7, 'GALLERY', 'http://localhost:8080/dev-images/7-1.webp', '기요미즈데라', 1),
    (7, 'GALLERY', 'http://localhost:8080/dev-images/7-2.webp', '아라시야마 대나무숲', 2),
    (8, 'THUMBNAIL', 'http://localhost:8080/dev-images/8-0.webp', '바나힐', 0),
    (8, 'GALLERY', 'http://localhost:8080/dev-images/8-1.webp', '호이안 등불 거리', 1),
    (8, 'GALLERY', 'http://localhost:8080/dev-images/8-2.webp', '미케 해변', 2),
    (9, 'THUMBNAIL', 'http://localhost:8080/dev-images/9-0.webp', '테를지 겨울 밤하늘', 0),
    (9, 'GALLERY', 'http://localhost:8080/dev-images/9-1.webp', '테를지 게르', 1),
    (9, 'GALLERY', 'http://localhost:8080/dev-images/9-2.webp', '설원 개썰매', 2),
    (10, 'THUMBNAIL', 'http://localhost:8080/dev-images/10-0.webp', '비에이 설원', 0),
    (10, 'GALLERY', 'http://localhost:8080/dev-images/10-1.webp', '노보리베쓰 지옥계곡', 1),
    (10, 'GALLERY', 'http://localhost:8080/dev-images/10-2.webp', '눈 내리는 노천탕', 2);
