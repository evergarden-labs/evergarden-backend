-- 아카이브 디자인 키 도입(ADR-071). 대표 색상(primary_color) 대신 앱에 내장된
-- 디자인 그림을 가리키는 키 문자열을 저장한다 — 정원 식물(ADR-067)과 같은 방식.

ALTER TABLE archives ADD COLUMN design_key VARCHAR(40);

UPDATE archives SET design_key = CASE theme
    WHEN 'BOOK'      THEN 'cover_forest'
    WHEN 'ALBUM'     THEN 'cover_forest'
    WHEN 'POLAROID'  THEN 'polaroid_white'
    WHEN 'SCRAPBOOK' THEN 'tape_pink'
END;

ALTER TABLE archives ALTER COLUMN design_key SET NOT NULL;
ALTER TABLE archives ADD CONSTRAINT archives_design_key_chk
    CHECK (design_key ~ '^(cover|polaroid|tape)_[a-z]{2,30}$');

ALTER TABLE archives DROP CONSTRAINT archives_color_chk;
ALTER TABLE archives DROP COLUMN primary_color;

COMMENT ON COLUMN archives.design_key IS
    '앱 내장 디자인 그림의 키(ADR-071). 접두어만 테마와 일치하면 되고, 정확한 키
     목록은 서버에 고정하지 않는다 — 디자인이 추가될 때마다 서버를 다시 배포하지
     않기 위해서다.';
