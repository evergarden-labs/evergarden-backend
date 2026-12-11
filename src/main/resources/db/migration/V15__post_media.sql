-- 게시물에 사진을 직접 붙일 수 있게 한다 (ADR-080)
--
-- 타임캡슐과 같은 모양의 연결 테이블이다. 게시물 행이 지워지면(탈퇴 정리 · ADR-079) 연결만
-- 함께 지워지고, media 행은 남았다가 가리키는 곳이 없으면 새벽 정리(ADR-078)가 지운다.

CREATE TABLE post_media (
    post_id    BIGINT   NOT NULL,
    media_id   BIGINT   NOT NULL,
    sort_order SMALLINT NOT NULL,
    PRIMARY KEY (post_id, media_id),
    CONSTRAINT pm_post_fk  FOREIGN KEY (post_id)  REFERENCES posts(id) ON DELETE CASCADE,
    CONSTRAINT pm_media_fk FOREIGN KEY (media_id) REFERENCES media(id)
);

-- 미디어 삭제 · 정리에서 "어디서 쓰이는지" 찾을 때
CREATE INDEX post_media_media_idx ON post_media (media_id);

COMMENT ON TABLE post_media IS '게시물에 직접 붙인 사진 (최대 10장, 사진만)';
COMMENT ON COLUMN post_media.sort_order IS '1부터. 첫 장이 피드 썸네일이 된다';
