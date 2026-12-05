-- 시/도별 지역 전용 정원 오브젝트 시딩(ADR-065·ADR-066).
-- region_code가 아니라 지역 이름으로 찾는다 — 코드는 콘텐츠랩(TourAPI) 라이브 응답값이라
-- 미리 알 수 없고, regions 테이블이 이미 동기화돼 있어야 한다(RegionSyncService.syncAll(),
-- 로컬은 SPRING_PROFILES_ACTIVE=dev,sync-regions ./gradlew bootRun로 1회 실행).
--
-- 이름이 regions에 없으면 그 행은 조용히 0건 삽입된다(INSERT ... SELECT의 정상 동작) —
-- 동기화 안 된 환경에서 실행해도 에러 없이 그냥 아무것도 안 들어간다.
-- 두 번 실행해도 안전하다 — 이미 그 지역(region_code UNIQUE, ADR-065)에 행이 있으면 새로 넣지 않고
-- 이름만 이 목록으로 맞춘다. 식물 이름은 디자인 에셋(앱 내장 그림)의 이름을 따른다 — 앱이 이 이름으로
-- 그림을 찾으므로(ADR-067) 바꿀 때는 앱의 그림 매핑도 같이 바꿔야 한다.
-- 예전 이름(은행나무·안동 소나무 등)으로 시딩된 환경도 이 스크립트를 한 번 다시 돌리면 이름이 바뀐다 —
-- id·사용자 보유 기록(user_garden_objects)은 그대로 남는다.

INSERT INTO garden_objects (region_code, name, type, max_stage, created_at, updated_at)
SELECT code, v.name, 'PLANT', 3, now(), now()
FROM (VALUES
    ('서울특별시', '찔레 덤불'),
    ('전남광주통합특별시', '붉은 튤립'),
    ('부산광역시', '동백꽃'),
    ('대구광역시', '튤립'),
    ('인천광역시', '해당화'),
    ('대전광역시', '팬지'),
    ('울산광역시', '금잔화'),
    ('세종특별자치시', '방울토마토'),
    ('경기도', '금빛 이삭'),
    ('충청북도', '루핀'),
    ('충청남도', '잎새풀'),
    ('경상북도', '꽈리'),
    ('경상남도', '수레국화'),
    ('제주특별자치도', '양배추'),
    ('강원특별자치도', '주목'),
    ('전북특별자치도', '백일홍')
) AS v(region_name, name)
JOIN regions ON regions.name = v.region_name AND regions.level = 'SIDO'
ON CONFLICT (region_code) DO UPDATE
    SET name = EXCLUDED.name, updated_at = now()
    WHERE garden_objects.name IS DISTINCT FROM EXCLUDED.name;
