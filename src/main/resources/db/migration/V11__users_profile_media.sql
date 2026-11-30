ALTER TABLE users ADD COLUMN profile_media_id BIGINT REFERENCES media(id);
ALTER TABLE users DROP COLUMN profile_image_url;

COMMENT ON COLUMN users.profile_media_id IS
    '프로필 사진 참조(ADR-068). URL을 저장하지 않는다 — 조회는 media와 같은 presigned
    GET 경로를 그대로 탄다(ADR-056)';
