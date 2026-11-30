ALTER TABLE garden_objects ADD CONSTRAINT garden_objects_name_uk UNIQUE (name);

COMMENT ON CONSTRAINT garden_objects_name_uk ON garden_objects IS
    '프론트가 이미지를 앱에 내장하고 name으로 로컬 asset을 매핑한다(ADR-067) —
    gardenObjectId는 환경마다 달라질 수 있는 자동증가값이라 매핑 키로 못 쓴다.
    name이 겹치면 그 매핑이 깨지므로 유니크로 막는다';
