-- 타임캡슐을 다른 사람 한 명에게도 보낼 수 있게 한다 (docs/capsule-recipient-review.md)
--
-- user_id는 그대로 "받는 사람"이다. 상태·열기·조건 판정은 받는 사람 한 명 기준이라 손대지 않는다.
-- 보낸 사람(sender_id)을 더하고, 각자 자기 목록에서만 지울 수 있게 지운 때를 따로 둔다.
-- 둘 다 지우면 그때 행을 실제로 지운다. 나에게 쓴 캡슐(sender_id = user_id)은 지금처럼 바로 지운다.

ALTER TABLE time_capsules ADD COLUMN sender_id BIGINT;
UPDATE time_capsules SET sender_id = user_id;
ALTER TABLE time_capsules ALTER COLUMN sender_id SET NOT NULL;
ALTER TABLE time_capsules
    ADD CONSTRAINT time_capsules_sender_fk FOREIGN KEY (sender_id) REFERENCES users(id);

ALTER TABLE time_capsules ADD COLUMN recipient_deleted_at TIMESTAMPTZ;
ALTER TABLE time_capsules ADD COLUMN sender_deleted_at TIMESTAMPTZ;

-- 보낸 캡슐 목록(최신순 커서)
CREATE INDEX time_capsules_sender_idx ON time_capsules (sender_id, id DESC);

COMMENT ON COLUMN time_capsules.user_id IS '받는 사람. 나에게 쓴 캡슐이면 sender_id와 같다';
COMMENT ON COLUMN time_capsules.sender_id IS '보낸(만든) 사람';
COMMENT ON COLUMN time_capsules.recipient_deleted_at IS '받는 사람이 자기 목록에서 지운 때. 보낸 사람 쪽에는 남는다';
COMMENT ON COLUMN time_capsules.sender_deleted_at IS '보낸 사람이 자기 목록에서 지운 때. 받는 사람 쪽에는 남는다';

-- 알림 종류: 캡슐을 받았어요 / 상대가 캡슐을 열었어요
ALTER TABLE notifications DROP CONSTRAINT notifications_type_chk;
ALTER TABLE notifications ADD CONSTRAINT notifications_type_chk
    CHECK (type IN ('COLLAB_INVITE','CAPSULE_UNLOCK','CAPSULE_RECEIVED','CAPSULE_OPENED','WARNING'));

ALTER TABLE notification_settings DROP CONSTRAINT ns_type_chk;
ALTER TABLE notification_settings ADD CONSTRAINT ns_type_chk
    CHECK (type IN ('COLLAB_INVITE','CAPSULE_UNLOCK','CAPSULE_RECEIVED','CAPSULE_OPENED','WARNING'));
