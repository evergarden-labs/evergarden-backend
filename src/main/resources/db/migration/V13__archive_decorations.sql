-- 아카이브 꾸미기 스티커·깃발(ADR-072). archive_items(사진)와 분리한 테이블이다 —
-- archive_items.media_id가 NOT NULL이라 미디어 없는 꾸밈 요소를 같은 테이블에
-- 넣으면 그 제약이 깨진다. 그림은 앱에 내장하고(ADR-071과 같은 방식) sticker_key만
-- 저장한다.

CREATE TABLE archive_decorations (
    id          BIGSERIAL     PRIMARY KEY,
    archive_id  BIGINT      NOT NULL,
    sticker_key VARCHAR(40) NOT NULL,
    layout      JSONB       NOT NULL,
    z_order     SMALLINT    NOT NULL,
    created_by  BIGINT      NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT archive_decorations_archive_fk FOREIGN KEY (archive_id) REFERENCES archives(id) ON DELETE CASCADE,
    CONSTRAINT archive_decorations_user_fk    FOREIGN KEY (created_by) REFERENCES users(id),
    CONSTRAINT archive_decorations_key_chk    CHECK (sticker_key ~ '^(st|flag)_[a-z]{2,30}$')
);
COMMENT ON COLUMN archive_decorations.layout IS '{x, y, width, height, rotation} — archive_items.layout과 같은 좌표계(캔버스 폭 기준 비율)';
COMMENT ON COLUMN archive_decorations.z_order IS '스티커끼리의 앞뒤 순서. 스티커는 항상 사진 위에 그린다';
COMMENT ON COLUMN archive_decorations.created_by IS '공동 편집에서 누가 붙였는지 표시용';
CREATE INDEX archive_decorations_archive_idx ON archive_decorations (archive_id, z_order);
