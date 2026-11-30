-- 시/도별 지역 전용 정원 오브젝트 시딩(ADR-065·ADR-066).
-- region_code가 아니라 지역 이름으로 찾는다 — 코드는 콘텐츠랩(TourAPI) 라이브 응답값이라
-- 미리 알 수 없고, regions 테이블이 이미 동기화돼 있어야 한다(RegionSyncService.syncAll(),
-- 로컬은 SPRING_PROFILES_ACTIVE=dev,sync-regions ./gradlew bootRun로 1회 실행).
--
-- 이름이 regions에 없으면 그 행은 조용히 0건 삽입된다(INSERT ... SELECT의 정상 동작) —
-- 동기화 안 된 환경에서 실행해도 에러 없이 그냥 아무것도 안 들어간다.
-- 두 번 실행해도 안전하다 — region_code UNIQUE 제약(ADR-065)에 걸리면 조용히 건너뛴다.

INSERT INTO garden_objects (region_code, name, type, max_stage, created_at, updated_at)
SELECT code, v.name, 'PLANT', 3, now(), now()
FROM (VALUES
    ('서울특별시', '은행나무'),
    ('전남광주통합특별시', '무등산 철쭉'),
    ('부산광역시', '동백나무'),
    ('대구광역시', '사과나무'),
    ('인천광역시', '소래풀'),
    ('대전광역시', '유성 느티나무'),
    ('울산광역시', '대왕암 해송'),
    ('세종특별자치시', '은행나무길 가로수'),
    ('경기도', '개나리'),
    ('충청북도', '속리산 소나무'),
    ('충청남도', '서산 해당화'),
    ('경상북도', '안동 소나무'),
    ('경상남도', '진해 벚꽃'),
    ('제주특별자치도', '감귤나무'),
    ('강원특별자치도', '전나무'),
    ('전북특별자치도', '벚나무')
) AS v(region_name, name)
JOIN regions ON regions.name = v.region_name AND regions.level = 'SIDO'
ON CONFLICT (region_code) DO NOTHING;
