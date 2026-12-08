package com.evergarden.evergardenbackend.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 복구 유예(30일)가 끝난 탈퇴 회원이 남긴 기록을 실제로 지운다(ADR-079).
 *
 * <p>{@code users} 행 자체는 익명화해서 남긴다 — 신고 · 제재 기록과, 다른 사람의 공동
 * 아카이브에 남긴 사진 · 꾸미기가 이 행을 가리키기 때문이다.
 *
 * <p>사진 파일(S3)은 여기서 지우지 않는다. 사진을 가리키던 아카이브 · 타임캡슐 · 프로필이
 * 사라지면 다음 새벽 안 쓰는 미디어 정리(ADR-078)가 S3와 {@code media} 행을 함께 지운다.
 *
 * <p>테이블을 여러 개 한 번에 지우므로 엔티티를 하나씩 불러오지 않고 SQL로 지운다. 지우는
 * 순서는 외래키 때문이다 — 남의 행이 가리키는 것(알림 대상 등)부터 정리한다.
 */
@Component
@RequiredArgsConstructor
public class WithdrawalDataPurger {

    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(Long userId) {
        purgeTimeCapsules(userId);
        purgeArchives(userId);
        purgeCommunity(userId);
        jdbc.update("DELETE FROM trips WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM region_visits WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM user_garden_objects WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM notifications WHERE user_id = ?", userId);
        jdbc.update("DELETE FROM notification_settings WHERE user_id = ?", userId);
    }

    /**
     * 내가 쓴 캡슐(나에게 쓴 것 · 남에게 보낸 것)은 지운다. 남이 나에게 보낸 캡슐은 그 사람의
     * 기록이라, 내 목록에서 지운 것으로만 표시한다 — 보낸 사람도 이미 지웠으면 그때 지운다(V14 규칙).
     */
    private void purgeTimeCapsules(Long userId) {
        String doomed = """
                SELECT id FROM time_capsules
                WHERE sender_id = ? OR (user_id = ? AND sender_deleted_at IS NOT NULL)
                """;
        jdbc.update("DELETE FROM notifications WHERE target_type = 'TIME_CAPSULE' AND target_id IN ("
                + doomed + ")", userId, userId);
        jdbc.update("DELETE FROM time_capsules WHERE id IN (" + doomed + ")", userId, userId);
        jdbc.update("""
                UPDATE time_capsules SET recipient_deleted_at = now()
                WHERE user_id = ? AND recipient_deleted_at IS NULL
                """, userId);
    }

    /**
     * 내 아카이브는 통째로 지운다(사진 칸 · 꾸미기 · 참여자는 CASCADE). 공동 편집은 탈퇴할 때
     * 이미 닫혔고, 참여자는 30일 동안 복제해 갈 수 있었다(ADR-054). 남의 아카이브에 참여했던
     * 기록은 지우되, 거기 올린 사진 · 꾸미기는 그 아카이브 주인의 기록으로 남긴다.
     */
    private void purgeArchives(Long userId) {
        jdbc.update("""
                DELETE FROM notifications WHERE target_type = 'ARCHIVE'
                AND target_id IN (SELECT id FROM archives WHERE owner_user_id = ?)
                """, userId);
        jdbc.update("DELETE FROM archives WHERE owner_user_id = ?", userId);
        jdbc.update("DELETE FROM archive_collaborators WHERE user_id = ?", userId);
    }

    /**
     * 내 게시물은 지운다(댓글 · 좋아요 · 지역은 CASCADE). 남의 게시물에 단 댓글은 직접 지울 때와
     * 같은 규칙으로 내용만 비운다(ADR-007) — 남이 단 대댓글이 딸려 있을 수 있어서다. 대댓글은
     * 직접 지울 때처럼 게시물의 댓글 수에서 뺀다. 좋아요는 지우고 좋아요 수에서 뺀다.
     */
    private void purgeCommunity(Long userId) {
        jdbc.update("DELETE FROM posts WHERE user_id = ?", userId);

        jdbc.update("""
                UPDATE posts p SET comment_count = GREATEST(p.comment_count - r.cnt, 0)
                FROM (SELECT post_id, count(*) AS cnt FROM comments
                      WHERE user_id = ? AND parent_comment_id IS NOT NULL AND status = 'ACTIVE'
                      GROUP BY post_id) r
                WHERE p.id = r.post_id
                """, userId);
        jdbc.update("""
                UPDATE comments SET status = 'DELETED', content = NULL, updated_at = now()
                WHERE user_id = ? AND status = 'ACTIVE'
                """, userId);

        jdbc.update("""
                UPDATE posts SET like_count = GREATEST(like_count - 1, 0)
                WHERE id IN (SELECT post_id FROM post_likes WHERE user_id = ?)
                """, userId);
        jdbc.update("DELETE FROM post_likes WHERE user_id = ?", userId);
    }
}
