ALTER TABLE garden_objects ADD CONSTRAINT garden_objects_region_code_uk UNIQUE (region_code);

COMMENT ON CONSTRAINT garden_objects_region_code_uk ON garden_objects IS
    '지역당 오브젝트는 하나다(ADR-065). region_code가 NULL인 공통 오브젝트는
    PostgreSQL이 NULL을 서로 다른 값으로 취급해 이 제약 밖이라 여러 개 허용된다';
