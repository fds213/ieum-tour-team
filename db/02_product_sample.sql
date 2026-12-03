-- 상품 영역의 개발용 예시 데이터. DB 컨테이너를 처음 만들 때 01_product_tables.sql 다음에 한 번 돈다.
--
-- - 파일 이름이 _sample.sql 로 끝나는 스크립트는 예시 데이터다. 시험 DB(Testcontainers)에는 넣지 않는다 —
--   시험은 자기 데이터(src/test/resources)로 돈다. 운영 DB에도 넣지 않는다.
-- - 화면의 가짜 데이터(frontend/src/mocks/product.js)를 만들 때 이 번호·값을 그대로 쓰면, 서버를 붙여도 화면이 같다.
-- - 출발건은 DB를 만든 날(한국 날짜)부터 120일 치를 만든다. 날이 많이 지나 출발건이 모자라면 DB를 새로 만든다
--   (docker compose down -v → docker compose up -d. 로컬 DB의 데이터가 모두 지워진다).
-- - 그림은 서버가 내보내는 예시 파일이다(backend/src/main/resources/static/dev-images). 서버 포트 8080을 전제로 한다.

-- ── 카테고리 (erd.md 3.1) ──
insert into category (id, parent_id, name, display_order, visible) values
    (1, null, '국내여행', 1, true),
    (2, null, '해외여행', 2, true),
    (3, null, '체험', 3, true),
    (11, 1, '화성', 1, true),
    (12, 1, '제주', 2, true),
    (13, 1, '서울', 3, true),
    (14, 1, '강원', 4, true),
    (21, 2, '일본', 1, true),
    (22, 2, '동남아', 2, true),
    (23, 2, '몽골', 3, true);

-- ── 상품 (erd.md 3.2). 모두 판매중·노출 ──
insert into travel_product (id, product_code, category_id, name, summary, product_type, region_type, country_region, nights, days, default_min_pax, default_max_pax, deposit_type, deposit_amount, deposit_rate, balance_due_days, highlights_html, detail_html, included_html, excluded_html, notice_html, cancel_policy_html, status, visible, display_order) values
    (1, 'HS-001', 11, '제부도 바닷길과 서해 낙조 당일여행', '하루 두 번 열리는 바닷길을 건너 제부도를 걷고, 궁평항 해넘이까지', 'PACKAGE', 'DOMESTIC', '경기 화성 서신면', 0, 1, 10, 40, 'FIXED', 20000, null, 3, '<ul><li>물때에 맞춰 건너는 제부도 바닷길</li><li>제부도 해안 데크길과 빨간 등대</li><li>궁평항 해넘이</li></ul>', '<p>화성 서쪽 바다를 하루에 돌아보는 당일 여행입니다. 바닷길이 열리는 시간에 맞춰 일정을 짭니다.</p><p>물때에 따라 일정 순서가 바뀔 수 있습니다.</p>', '<ul><li>전용 버스</li><li>점심 (바지락 칼국수)</li><li>여행자 보험</li></ul>', '<ul><li>저녁 식사</li><li>개인 경비</li></ul>', '<h4>모이는 곳</h4><p>화성시청 정문 앞, 오전 8시 30분</p><h4>준비물</h4><p>바람막이, 편한 신발</p>', '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>', 'ON_SALE', true, 3),
    (2, 'HS-002', 3, '전곡항 요트 타고 서해 바다 체험', '전곡항 마리나에서 요트로 1시간 30분, 바다 위에서 보는 화성', 'ACTIVITY', 'DOMESTIC', '경기 화성 전곡항', 0, 1, 2, 12, 'RATE', null, 30, 1, '<ul><li>회차별 12명 정원의 세일링 요트</li><li>선장님이 들려주는 서해 이야기</li></ul>', '<p>전곡항 마리나에서 출발해 누에섬 앞바다까지 다녀오는 요트 체험입니다. 회차를 골라 신청합니다.</p>', '<ul><li>요트 승선</li><li>구명조끼</li><li>음료 1잔</li></ul>', '<ul><li>교통편 (전곡항까지 각자 오셔야 합니다)</li></ul>', '<h4>모이는 곳</h4><p>전곡항 마리나 매표소 앞, 시작 20분 전</p><h4>나이</h4><p>만 7세 미만은 탈 수 없습니다.</p><h4>날씨</h4><p>풍랑 특보가 나면 전액 환불합니다.</p>', '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>', 'ON_SALE', true, 5),
    (3, 'JJ-001', 12, '제주 동쪽 오름과 우도 3일', '다랑쉬오름 일출, 우도 자전거, 성산 해녀의 집까지', 'PACKAGE', 'DOMESTIC', '제주 동부', 2, 3, 6, 20, 'FIXED', 100000, null, 14, '<ul><li>다랑쉬오름에서 맞는 일출</li><li>우도 해안도로 자전거 한 바퀴</li><li>성산 해녀의 집 점심</li></ul>', '<p>제주 동쪽의 오름과 바다를 천천히 걷는 3일입니다. 하루 걷는 거리는 6km 안팎입니다.</p>', '<ul><li>왕복 항공 (김포–제주)</li><li>숙박 2박 (2인 1실)</li><li>일정표의 식사</li><li>전용 차량·가이드</li></ul>', '<ul><li>1인실 추가 요금</li><li>개인 경비</li></ul>', '<h4>준비물</h4><p>편한 운동화, 얇은 겉옷 여러 벌</p><h4>미팅 장소</h4><p>김포공항 국내선 2층 3번 출구 앞, 출발 1시간 전</p>', '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>', 'ON_SALE', true, 1),
    (4, 'JJ-002', 12, '제주 올레 7·8코스 걷기 4일', '외돌개에서 대평포구까지, 서귀포 바닷길을 사흘에 나눠 걷는다', 'PACKAGE', 'DOMESTIC', '제주 서귀포', 3, 4, 6, 16, 'FIXED', 150000, null, 14, '<ul><li>올레 7코스 외돌개 길</li><li>대평포구 박수기정</li></ul>', '<p>하루 10–15km를 걷습니다. 걷기에 익숙한 분께 맞습니다.</p>', '<ul><li>왕복 항공</li><li>숙박 3박</li><li>짐 옮기기</li></ul>', '<ul><li>점심·저녁</li></ul>', '<p>만 7세 미만은 신청할 수 없습니다.</p>', '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>', 'ON_SALE', true, 9),
    (5, 'SE-001', 13, '서울 궁궐 산책과 북촌 한옥 1박 2일', '경복궁·창덕궁 후원을 해설과 함께 걷고, 한옥에서 하룻밤', 'PACKAGE', 'DOMESTIC', '서울 종로', 1, 2, 6, 25, 'FIXED', 50000, null, 7, '<ul><li>창덕궁 후원 해설 관람</li><li>북촌 한옥 숙박</li></ul>', '<p>화성에서 버스로 출발해 서울 궁궐을 돌아봅니다.</p>', '<ul><li>전용 버스</li><li>한옥 숙박 1박</li><li>궁궐 입장료</li></ul>', '<ul><li>개인 경비</li></ul>', '<p>한옥은 방마다 화장실을 함께 씁니다.</p>', '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>', 'ON_SALE', true, 6),
    (6, 'GW-001', 14, '설악산 눈꽃과 속초 대포항 1박 2일', '권금성 케이블카로 오르는 겨울 설악, 대포항 회센터 저녁', 'PACKAGE', 'DOMESTIC', '강원 속초', 1, 2, 10, 35, 'FIXED', 50000, null, 7, '<ul><li>권금성 케이블카</li><li>속초 중앙시장·대포항</li></ul>', '<p>눈이 많이 오면 케이블카가 쉬고 신흥사 산책으로 바뀝니다.</p>', '<ul><li>전용 버스</li><li>숙박 1박</li><li>케이블카</li></ul>', '<ul><li>저녁 식사</li></ul>', '<p>아이젠을 챙겨 주세요.</p>', '<p>(예시) 국내여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 5일 전까지 알리면: 전액 환불</li><li>2일 전까지: 여행요금의 10% 공제</li><li>1일 전까지: 20% 공제</li><li>당일: 30% 공제</li></ul>', 'ON_SALE', true, 7),
    (7, 'JP-001', 21, '오사카·교토 4일 — 료칸 1박 포함', '도톤보리 먹거리, 교토 기요미즈데라, 아라시야마 대나무숲과 온천 료칸', 'PACKAGE', 'OVERSEAS', '일본 오사카·교토', 3, 4, 6, 24, 'FIXED', 300000, null, 21, '<ul><li>교토 기요미즈데라와 기온 거리</li><li>아라시야마 대나무숲</li><li>온천 료칸 1박 (가이세키 저녁)</li></ul>', '<p>오사카에서 2박, 교토 근교 료칸에서 1박 합니다. 인솔자가 함께 갑니다.</p>', '<ul><li>왕복 항공·유류할증료</li><li>숙박 3박</li><li>일정표의 식사·입장료</li><li>여행자 보험</li></ul>', '<ul><li>가이드·기사 경비 (1인 4만 원, 현지 지불)</li><li>개인 경비</li></ul>', '<h4>여권</h4><p>출발일 기준 6개월 이상 남은 여권이 필요합니다. 여권 정보는 예약 확정 뒤 담당자가 따로 받습니다.</p><h4>쇼핑</h4><p>쇼핑 센터 방문 없음</p>', '<p>(예시) 국외여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 30일 전까지 알리면: 계약금 환불</li><li>20일 전까지: 여행요금의 10% 배상</li><li>10일 전까지: 15% 배상</li><li>8일 전까지: 20% 배상</li><li>1일 전까지: 30% 배상</li><li>당일: 50% 배상</li></ul><p>항공권 발권 뒤에는 항공사 규정에 따른 수수료가 더해질 수 있습니다.</p>', 'ON_SALE', true, 2),
    (8, 'VN-001', 22, '다낭·호이안 5일 — 바나힐과 올드타운', '바나힐 골든브릿지, 호이안 등불 거리, 미케 해변 리조트', 'PACKAGE', 'OVERSEAS', '베트남 다낭', 3, 5, 6, 30, 'RATE', null, 20, 21, '<ul><li>바나힐 케이블카</li><li>호이안 올드타운 야경</li></ul>', '<p>밤 비행기로 출발해 5일째 아침에 돌아옵니다.</p>', '<ul><li>왕복 항공</li><li>리조트 3박</li><li>바나힐 입장권</li></ul>', '<ul><li>가이드 경비 (1인 50달러)</li></ul>', '<p>여권 정보는 예약 확정 뒤 담당자가 따로 받습니다.</p>', '<p>(예시) 국외여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 30일 전까지 알리면: 계약금 환불</li><li>20일 전까지: 여행요금의 10% 배상</li><li>10일 전까지: 15% 배상</li><li>8일 전까지: 20% 배상</li><li>1일 전까지: 30% 배상</li><li>당일: 50% 배상</li></ul><p>항공권 발권 뒤에는 항공사 규정에 따른 수수료가 더해질 수 있습니다.</p>', 'ON_SALE', true, 4),
    (9, 'MN-001', 23, '몽골 테를지 겨울 게르와 개썰매 5일', '얼어붙은 툴강 위의 개썰매, 게르 난롯가에서 보는 겨울 별', 'PACKAGE', 'OVERSEAS', '몽골 테를지', 4, 5, 5, 15, 'FIXED', 1000000, null, 21, '<ul><li>개썰매·말썰매</li><li>게르 2박</li></ul>', '<p>영하 25도까지 내려갑니다. 방한 장비 목록을 꼭 확인해 주세요.</p>', '<ul><li>왕복 항공</li><li>게르 2박·호텔 2박</li><li>모든 식사</li></ul>', '<ul><li>1인 게르 추가 요금</li></ul>', '<p>만 7세 미만은 신청할 수 없습니다. 특수지역 특별약관이 적용됩니다.</p>', '<p>(예시) 국외여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 30일 전까지 알리면: 계약금 환불</li><li>20일 전까지: 여행요금의 10% 배상</li><li>10일 전까지: 15% 배상</li><li>8일 전까지: 20% 배상</li><li>1일 전까지: 30% 배상</li><li>당일: 50% 배상</li></ul><p>항공권 발권 뒤에는 항공사 규정에 따른 수수료가 더해질 수 있습니다.</p>', 'ON_SALE', true, 8),
    (10, 'JP-002', 21, '홋카이도 노보리베쓰 온천 5일', '오타루 운하, 비에이 설원, 노보리베쓰 지옥계곡 온천', 'FREE', 'OVERSEAS', '일본 홋카이도', 4, 5, 2, 20, 'FIXED', 300000, null, 21, '<ul><li>비에이 설원</li><li>노보리베쓰 온천 2박</li></ul>', '<p>출발일을 준비하고 있습니다.</p>', null, null, null, '<p>(예시) 국외여행 표준약관과 소비자분쟁해결기준에 따릅니다.</p><ul><li>여행 시작 30일 전까지 알리면: 계약금 환불</li><li>20일 전까지: 여행요금의 10% 배상</li><li>10일 전까지: 15% 배상</li><li>8일 전까지: 20% 배상</li><li>1일 전까지: 30% 배상</li><li>당일: 50% 배상</li></ul><p>항공권 발권 뒤에는 항공사 규정에 따른 수수료가 더해질 수 있습니다.</p>', 'ON_SALE', true, 10);

-- ── 이미지 (erd.md 3.3). 번호 = 상품 번호 × 100 + 순서 ──
insert into product_image (id, product_id, image_type, file_url, alt_text, display_order) values
    (100, 1, 'THUMBNAIL', 'http://localhost:8080/dev-images/1-0.svg', '제부도 바닷길', 0),
    (101, 1, 'GALLERY', 'http://localhost:8080/dev-images/1-1.svg', '제부도 해안 데크길', 1),
    (102, 1, 'GALLERY', 'http://localhost:8080/dev-images/1-2.svg', '궁평항 해넘이', 2),
    (200, 2, 'THUMBNAIL', 'http://localhost:8080/dev-images/2-0.svg', '전곡항 요트', 0),
    (201, 2, 'GALLERY', 'http://localhost:8080/dev-images/2-1.svg', '누에섬 앞바다', 1),
    (300, 3, 'THUMBNAIL', 'http://localhost:8080/dev-images/3-0.svg', '다랑쉬오름 능선', 0),
    (301, 3, 'GALLERY', 'http://localhost:8080/dev-images/3-1.svg', '우도 해안도로', 1),
    (302, 3, 'GALLERY', 'http://localhost:8080/dev-images/3-2.svg', '성산일출봉', 2),
    (400, 4, 'THUMBNAIL', 'http://localhost:8080/dev-images/4-0.svg', '외돌개', 0),
    (401, 4, 'GALLERY', 'http://localhost:8080/dev-images/4-1.svg', '박수기정', 1),
    (500, 5, 'THUMBNAIL', 'http://localhost:8080/dev-images/5-0.svg', '경복궁 근정전', 0),
    (501, 5, 'GALLERY', 'http://localhost:8080/dev-images/5-1.svg', '북촌 한옥 골목', 1),
    (600, 6, 'THUMBNAIL', 'http://localhost:8080/dev-images/6-0.svg', '설악산 눈꽃', 0),
    (601, 6, 'GALLERY', 'http://localhost:8080/dev-images/6-1.svg', '대포항', 1),
    (700, 7, 'THUMBNAIL', 'http://localhost:8080/dev-images/7-0.svg', '도톤보리', 0),
    (701, 7, 'GALLERY', 'http://localhost:8080/dev-images/7-1.svg', '기요미즈데라', 1),
    (702, 7, 'GALLERY', 'http://localhost:8080/dev-images/7-2.svg', '아라시야마 대나무숲', 2),
    (800, 8, 'THUMBNAIL', 'http://localhost:8080/dev-images/8-0.svg', '바나힐', 0),
    (801, 8, 'GALLERY', 'http://localhost:8080/dev-images/8-1.svg', '호이안 등불 거리', 1),
    (900, 9, 'THUMBNAIL', 'http://localhost:8080/dev-images/9-0.svg', '테를지 겨울 밤하늘', 0),
    (901, 9, 'GALLERY', 'http://localhost:8080/dev-images/9-1.svg', '게르', 1),
    (1000, 10, 'THUMBNAIL', 'http://localhost:8080/dev-images/10-0.svg', '비에이 설원', 0);

-- ── 일정 (erd.md 3.4). 번호 = 상품 번호 × 100 + 일차 ──
insert into product_itinerary (id, product_id, day_no, title, content_html, hotel, meal_breakfast, meal_lunch, meal_dinner) values
    (101, 1, 1, '화성시청 → 제부도 → 궁평항 → 화성시청', '<ul><li>08:30 화성시청 출발</li><li>10:00 제부도 바닷길 건너기</li><li>12:00 점심</li><li>14:00 해안 데크길 산책</li><li>17:00 궁평항 해넘이</li><li>19:30 화성시청 도착</li></ul>', null, '불포함', '바지락 칼국수', '불포함'),
    (201, 2, 1, '전곡항 마리나 → 누에섬 앞바다 → 전곡항', '<p>요트 승선 1시간 30분. 시작 시각은 회차마다 다릅니다.</p>', null, null, null, null),
    (301, 3, 1, '김포 → 제주, 성산', '<p>제주 도착 후 성산일출봉에 오르고 섭지코지를 걷습니다.</p>', '성산 바다호텔 또는 동급', '불포함', '고기국수', '흑돼지 구이'),
    (302, 3, 2, '우도', '<p>배로 우도에 들어가 해안도로를 자전거로 돕니다.</p>', '성산 바다호텔 또는 동급', '호텔식', '해녀의 집', '자유식'),
    (303, 3, 3, '다랑쉬오름 → 제주 → 김포', '<p>새벽에 다랑쉬오름에서 일출을 보고 공항으로 갑니다.</p>', null, '도시락', '자유식', '불포함'),
    (401, 4, 1, '김포 → 제주, 서귀포', '<p>서귀포 숙소에 짐을 풀고 이중섭 거리를 걷습니다.</p>', '서귀포 게스트하우스', null, null, null),
    (402, 4, 2, '올레 7코스', null, '서귀포 게스트하우스', '포함', null, null),
    (403, 4, 3, '올레 8코스', null, '중문 숙소', '포함', null, null),
    (404, 4, 4, '제주 → 김포', null, null, '포함', null, null),
    (501, 5, 1, '병점역 → 경복궁 → 북촌', null, '북촌 한옥 스테이', null, '한정식', '자유식'),
    (502, 5, 2, '창덕궁 후원 → 병점역', null, null, '한식', '자유식', null),
    (601, 6, 1, '화성시청 → 설악산', null, '속초 리조트', null, '산채비빔밥', '자유식'),
    (602, 6, 2, '속초 중앙시장 → 화성시청', null, null, '리조트 조식', '자유식', null),
    (701, 7, 1, '인천 → 오사카', '<p>간사이 공항 도착 후 오사카성과 도톤보리를 돌아봅니다.</p>', '오사카 난바 호텔 또는 동급', '기내식', '오코노미야키', '자유식'),
    (702, 7, 2, '교토', '<p>기요미즈데라, 산넨자카, 기온 거리를 걷습니다.</p>', '오사카 난바 호텔 또는 동급', '호텔식', '유도후 정식', '자유식'),
    (703, 7, 3, '아라시야마 → 료칸', '<p>대나무숲과 도게쓰교를 지나 료칸으로 갑니다.</p>', '교토 근교 온천 료칸', '호텔식', '소바', '가이세키'),
    (704, 7, 4, '오사카 → 인천', null, null, '료칸 조식', '기내식', null),
    (801, 8, 1, '인천 → 다낭', null, '미케 해변 리조트', null, null, '기내식'),
    (802, 8, 2, '바나힐', null, '미케 해변 리조트', '리조트식', '뷔페', '해산물'),
    (803, 8, 3, '호이안', null, '미케 해변 리조트', '리조트식', '현지식', '자유식'),
    (804, 8, 4, '자유 시간 → 공항', null, '기내', '리조트식', '자유식', '현지식'),
    (805, 8, 5, '인천 도착', null, null, '기내식', null, null),
    (901, 9, 1, '인천 → 울란바토르', null, '울란바토르 호텔', null, '기내식', '현지식'),
    (902, 9, 2, '테를지 국립공원', null, '테를지 게르', '호텔식', '허르헉', '게르식'),
    (903, 9, 3, '개썰매·말썰매', null, '테를지 게르', '게르식', '게르식', '게르식'),
    (904, 9, 4, '울란바토르 시내', null, '울란바토르 호텔', '게르식', '현지식', '샤부샤부'),
    (905, 9, 5, '울란바토르 → 인천', null, null, '기내식', null, null);

-- ── 출발건 (erd.md 3.5) ──
-- 만드는 규칙 (화면 가짜 데이터 frontend/src/mocks/product.js 의 makeDeparture 와 같게 맞춘다):
--   번호     = 상품 번호 × 10,000,000 + 출발일(YYMMDD) × 10 + 회차
--   예약 인원 = 해시 % (정원 + 1), 상태 = 해시를 256으로 나눈 몫이 11의 배수면 예약마감(CLOSED),
--              예약 인원이 정원의 절반 이상이면 출발확정(GUARANTEED), 아니면 모객중(OPEN)
--   해시     = FNV-1a 32비트("상품 번호:출발일:회차") — 날이 바뀌어도 같은 출발건은 같은 값이다
create or replace function pg_temp.seed_fnv1a(input text) returns bigint
language plpgsql immutable as $$
declare
    h bigint := 2166136261;
begin
    for i in 1..length(input) loop
        h := ((h # ascii(substr(input, i, 1))) * 16777619) % 4294967296;
    end loop;
    return h;
end;
$$;

insert into travel_departure (id, product_id, departure_date, return_date, start_time, departure_place, flight_info,
                              min_pax, max_pax, reserved_pax, booking_deadline, status)
with plan (product_id, days, weekdays, start_times, min_pax, max_pax, departure_place, flight_info, deadline_days_before) as (
    values
        (1, 1, array[0, 3, 6], array[null::time], 10, 40, '화성시청', null, 1::integer),
        (2, 1, array[0, 5, 6], array[time '10:00', time '14:00', time '16:30'], 2, 12, '전곡항 마리나', null, null::integer),
        (3, 3, array[1, 4], array[null::time], 6, 20, '김포', '가는 편 07:30 김포 출발 · 오는 편 19:40 제주 출발', 3::integer),
        (4, 4, array[2], array[null::time], 6, 16, '김포', '가는 편 08:10 김포 출발 · 오는 편 18:20 제주 출발', 5::integer),
        (5, 2, array[6], array[null::time], 6, 25, '병점역 1번 출구', null, 2::integer),
        (6, 2, array[3, 6], array[null::time], 10, 35, '화성시청', null, 2::integer),
        (7, 4, array[4], array[null::time], 6, 24, '인천', '가는 편 7C1302 09:10 인천 출발 · 오는 편 7C1305 15:20 간사이 출발', 10::integer),
        (8, 5, array[3, 6], array[null::time], 6, 30, '인천', '가는 편 VJ879 18:50 인천 출발 · 오는 편 VJ878 00:45 다낭 출발', 10::integer),
        (9, 5, array[5], array[null::time], 5, 15, '인천', '가는 편 OM302 09:40 인천 출발 · 오는 편 OM301 01:30 울란바토르 출발', 14::integer)
), slot as (
    select plan.*, s.start_time, (s.n - 1)::integer as slot
    from plan
    cross join lateral unnest(plan.start_times) with ordinality as s (start_time, n)
), day as (
    select generate_series(today, today + 120, interval '1 day')::date as departure_date
    from (select (now() at time zone 'Asia/Seoul')::date as today) t
), generated as (
    select slot.*, day.departure_date,
           pg_temp.seed_fnv1a(slot.product_id || ':' || to_char(day.departure_date, 'YYYY-MM-DD') || ':' || slot.slot) as h
    from slot
    join day on extract(dow from day.departure_date)::integer = any (slot.weekdays)
)
select product_id * 10000000 + to_char(departure_date, 'YYMMDD')::bigint * 10 + slot,
       product_id, departure_date, departure_date + (days - 1), start_time, departure_place, flight_info,
       least(min_pax, max_pax), max_pax,
       h % (max_pax + 1),
       case when deadline_days_before is null then null
            else ((departure_date - deadline_days_before) + time '18:00') at time zone 'Asia/Seoul' end,
       case when (h / 256) % 11 = 0 then 'CLOSED'
            when (h % (max_pax + 1)) * 2 >= max_pax then 'GUARANTEED'
            else 'OPEN' end
from generated;

-- ── 출발건 가격 (erd.md 3.6) ──
-- 가격 규칙: 성수기(12/20–1/3) 15%, 금·토 출발 10%를 더하고 천 원 단위로 반올림한다.
-- 번호 규칙으로 만든 출발건(위)에만 넣는다.
insert into departure_price (departure_id, age_type, price, age_rule_text)
with base_price (product_id, age_type, price, age_rule_text, peak, weekend_extra) as (
    values
        (1, 'ADULT', 59000, '만 12세 이상', false, false),
        (1, 'CHILD', 49000, '만 2세 이상 12세 미만', false, false),
        (1, 'INFANT', 0, '만 2세 미만', false, false),
        (2, 'ADULT', 45000, '만 13세 이상', false, false),
        (2, 'CHILD', 35000, '만 7세 이상 13세 미만', false, false),
        (3, 'ADULT', 489000, '만 12세 이상', true, false),
        (3, 'CHILD', 449000, '만 2세 이상 12세 미만', true, false),
        (3, 'INFANT', 50000, '만 2세 미만', true, false),
        (4, 'ADULT', 620000, '만 12세 이상', true, false),
        (4, 'CHILD', 590000, '만 7세 이상 12세 미만', true, false),
        (5, 'ADULT', 189000, '만 12세 이상', false, false),
        (5, 'CHILD', 159000, '만 2세 이상 12세 미만', false, false),
        (5, 'INFANT', 30000, '만 2세 미만', false, false),
        (6, 'ADULT', 219000, '만 12세 이상', true, true),
        (6, 'CHILD', 189000, '만 2세 이상 12세 미만', true, true),
        (6, 'INFANT', 40000, '만 2세 미만', true, true),
        (7, 'ADULT', 1190000, '만 12세 이상', true, false),
        (7, 'CHILD', 1090000, '만 2세 이상 12세 미만', true, false),
        (7, 'INFANT', 150000, '만 2세 미만', true, false),
        (8, 'ADULT', 899000, '만 12세 이상', true, false),
        (8, 'CHILD', 799000, '만 2세 이상 12세 미만', true, false),
        (8, 'INFANT', 120000, '만 2세 미만', true, false),
        (9, 'ADULT', 1590000, '만 12세 이상', false, false),
        (9, 'CHILD', 1490000, '만 7세 이상 12세 미만', false, false)
)
select d.id, b.age_type,
       -- 가짜 데이터(JavaScript)와 같은 값이 나오게 배정밀도 실수(float8)로 계산하고 Math.round 처럼 반올림한다.
       -- 정확한 십진수로 계산하면 50,000원 × 1.15 같은 경계에서 천 원이 달라진다(JS: 57,499.999… → 57,000원).
       (floor(b.price::float8
              * ((case when b.peak and (to_char(d.departure_date, 'MM-DD') >= '12-20'
                                        or to_char(d.departure_date, 'MM-DD') <= '01-03') then 1.15::float8 else 1 end)
                 * (case when b.weekend_extra and extract(dow from d.departure_date) in (5, 6) then 1.1::float8 else 1 end))
              / 1000 + 0.5) * 1000)::bigint,
       b.age_rule_text
from travel_departure d
join base_price b on b.product_id = d.product_id
where d.id / 10000000 = d.product_id;

-- ── 번호를 정해 넣었으니 다음 자동 번호를 그 뒤로 옮긴다 ──
select setval(pg_get_serial_sequence('category', 'id'), (select coalesce(max(id), 1) from category));
select setval(pg_get_serial_sequence('travel_product', 'id'), (select coalesce(max(id), 1) from travel_product));
select setval(pg_get_serial_sequence('product_image', 'id'), (select coalesce(max(id), 1) from product_image));
select setval(pg_get_serial_sequence('product_itinerary', 'id'), (select coalesce(max(id), 1) from product_itinerary));
select setval(pg_get_serial_sequence('travel_departure', 'id'), (select coalesce(max(id), 1) from travel_departure));
select setval(pg_get_serial_sequence('departure_price', 'id'), (select coalesce(max(id), 1) from departure_price));
