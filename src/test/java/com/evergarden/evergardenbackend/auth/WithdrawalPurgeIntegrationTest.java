package com.evergarden.evergardenbackend.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.evergarden.evergardenbackend.auth.service.AuthService;
import com.evergarden.evergardenbackend.support.IntegrationTest;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * 유예가 끝난 탈퇴 회원의 기록 삭제(ADR-079)를 실제 PostgreSQL에서 확인한다 — 외래키가 걸린
 * 테이블을 여러 개 지우므로, 순서가 틀리면 여기서 제약 위반으로 깨진다.
 *
 * <p>A가 탈퇴한 사람, B가 남아 있는 사람이다. A의 기록은 사라지고, B의 기록과 B가 받은
 * 쪽에서 B의 것으로 남아야 할 것은 그대로인지 본다.
 */
@Transactional
class WithdrawalPurgeIntegrationTest extends IntegrationTest {

    @Autowired AuthService authService;
    @Autowired UserRepository userRepository;
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager entityManager;

    Long a;
    Long b;

    @BeforeEach
    void setUp() {
        b = userRepository.save(User.builder().nickname("남는사람").build()).getId();
    }

    /** 탈퇴시킨다. 엔티티로 바꿔야 영속성 컨텍스트와 DB가 어긋나지 않는다(익명화가 엔티티를 고친다). */
    private void withdrawA(int daysAgo) {
        User user = User.builder().nickname("탈퇴할사람").build();
        user.withdraw(LocalDateTime.now().minusDays(daysAgo));
        a = userRepository.saveAndFlush(user).getId();
    }

    private void region() {
        jdbc.update("""
                INSERT INTO regions (code, level, name, center_lat, center_lng)
                VALUES ('T9', 'SIDO', '삭제시험도', 37.5, 127.0) ON CONFLICT DO NOTHING
                """);
    }

    private Long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private long count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private Long media(Long owner) {
        return id("INSERT INTO media (user_id, status, type, storage_key) VALUES (?, 'READY', 'IMAGE', 'media/t/p.jpg') RETURNING id", owner);
    }

    private Long archive(Long owner) {
        return id("""
                INSERT INTO archives (owner_user_id, title, theme, design_key)
                VALUES (?, '시험', 'ALBUM', 'cover_forest') RETURNING id
                """, owner);
    }

    private Long item(Long archiveId, Long mediaId) {
        return id("""
                INSERT INTO archive_items (archive_id, media_id, sort_order, layout)
                VALUES (?, ?, 1, '{"x":0.1,"y":0.1,"width":0.5,"height":0.3,"rotation":0}'::jsonb) RETURNING id
                """, archiveId, mediaId);
    }

    private Long capsule(Long recipient, Long sender) {
        return id("""
                INSERT INTO time_capsules (user_id, sender_id, title, content, unlock_type, unlock_date)
                VALUES (?, ?, '시험', '내용', 'DATE', current_date + 30) RETURNING id
                """, recipient, sender);
    }

    private Long post(Long owner) {
        return id("INSERT INTO posts (user_id, content, share_type) VALUES (?, '글', 'COURSE') RETURNING id", owner);
    }

    private Long comment(Long postId, Long writer, Long parentId) {
        return id("INSERT INTO comments (post_id, user_id, parent_comment_id, content) VALUES (?, ?, ?, '댓글') RETURNING id",
                postId, writer, parentId);
    }

    private void notify(Long to, String type, String targetType, Long targetId) {
        jdbc.update("INSERT INTO notifications (user_id, type, title, target_type, target_id) VALUES (?, ?, '알림', ?, ?)",
                to, type, targetType, targetId);
    }

    private boolean exists(String table, Long rowId) {
        return count("SELECT count(*) FROM " + table + " WHERE id = ?", rowId) > 0;
    }

    @Test
    @DisplayName("탈퇴한 사람의 여행 · 아카이브 · 캡슐 · 글 · 정원 · 알림은 지우고, 남은 사람의 기록은 지킨다")
    void 유예가_끝나면_기록을_지운다() {
        withdrawA(40);
        region();
        // A의 여행 · 정원 · 알림
        Long trip = id("INSERT INTO trips (user_id, title, start_date, end_date) VALUES (?, '여행', current_date, current_date) RETURNING id", a);
        jdbc.update("INSERT INTO region_visits (user_id, region_code, lat, lng) VALUES (?, 'T9', 37.5, 127.0)", a);
        Long object = id("""
                INSERT INTO garden_objects (region_code, name, type, max_stage) VALUES (NULL, '삭제시험꽃', 'PLANT', 3) RETURNING id
                """);
        jdbc.update("INSERT INTO user_garden_objects (user_id, garden_object_id) VALUES (?, ?)", a, object);
        jdbc.update("INSERT INTO notification_settings (user_id, type, enabled) VALUES (?, 'COLLAB_INVITE', false)", a);
        notify(a, "WARNING", null, null);

        // A의 아카이브에 B가 참여 · 초대 알림
        Long aArchive = archive(a);
        Long aPhoto = media(a);
        item(aArchive, aPhoto);
        jdbc.update("INSERT INTO archive_collaborators (archive_id, user_id, role, status) VALUES (?, ?, 'EDITOR', 'LEFT')", aArchive, b);
        notify(b, "COLLAB_INVITE", "ARCHIVE", aArchive);

        // B의 아카이브에 A가 참여해 사진을 올림 → 사진 칸은 B의 기록으로 남는다
        Long bArchive = archive(b);
        Long aPhotoInB = media(a);
        Long keptItem = item(bArchive, aPhotoInB);
        jdbc.update("INSERT INTO archive_collaborators (archive_id, user_id, role, status) VALUES (?, ?, 'EDITOR', 'LEFT')", bArchive, a);

        // 캡슐: A가 자신에게 · A가 B에게 · B가 A에게(B는 아직 안 지움) · B가 A에게(B도 지움)
        Long selfCapsule = capsule(a, a);
        Long aToB = capsule(b, a);
        notify(b, "CAPSULE_RECEIVED", "TIME_CAPSULE", aToB);
        Long bToA = capsule(a, b);
        Long bToAGone = capsule(a, b);
        jdbc.update("UPDATE time_capsules SET sender_deleted_at = now() WHERE id = ?", bToAGone);

        // 커뮤니티: A의 글(B가 댓글 · 좋아요) · B의 글(A의 댓글에 B가 답글, A가 B 댓글에 답글, A가 좋아요)
        Long aPost = post(a);
        comment(aPost, b, null);
        jdbc.update("INSERT INTO post_likes (post_id, user_id) VALUES (?, ?)", aPost, b);
        Long bPost = post(b);
        Long aComment = comment(bPost, a, null);
        Long bReply = comment(bPost, b, aComment);
        Long bComment = comment(bPost, b, null);
        Long aReply = comment(bPost, a, bComment);
        jdbc.update("INSERT INTO post_likes (post_id, user_id) VALUES (?, ?)", bPost, a);
        jdbc.update("UPDATE posts SET comment_count = 4, like_count = 1 WHERE id = ?", bPost);

        int processed = authService.anonymizeExpiredWithdrawals(LocalDateTime.now());
        entityManager.flush();

        assertThat(processed).isEqualTo(1);
        // A의 것은 사라진다
        assertThat(exists("trips", trip)).isFalse();
        assertThat(count("SELECT count(*) FROM region_visits WHERE user_id = ?", a)).isZero();
        assertThat(count("SELECT count(*) FROM user_garden_objects WHERE user_id = ?", a)).isZero();
        assertThat(count("SELECT count(*) FROM notification_settings WHERE user_id = ?", a)).isZero();
        assertThat(count("SELECT count(*) FROM notifications WHERE user_id = ?", a)).isZero();
        assertThat(exists("archives", aArchive)).isFalse();
        assertThat(count("SELECT count(*) FROM archive_collaborators WHERE user_id = ?", a)).isZero();
        assertThat(exists("time_capsules", selfCapsule)).isFalse();
        assertThat(exists("time_capsules", aToB)).isFalse();
        assertThat(exists("time_capsules", bToAGone)).isFalse();
        assertThat(exists("posts", aPost)).isFalse();
        assertThat(count("SELECT count(*) FROM post_likes WHERE user_id = ?", a)).isZero();
        assertThat(jdbc.queryForObject("SELECT nickname FROM users WHERE id = ?", String.class, a)).isEqualTo("탈퇴회원" + a);

        // B가 받은, A의 기록을 가리키던 알림은 사라지고
        assertThat(count("SELECT count(*) FROM notifications WHERE user_id = ?", b)).isZero();

        // B의 것은 남는다
        assertThat(exists("archives", bArchive)).isTrue();
        assertThat(exists("archive_items", keptItem)).isTrue();
        assertThat(exists("time_capsules", bToA)).isTrue();
        assertThat(jdbc.queryForObject("SELECT recipient_deleted_at IS NOT NULL FROM time_capsules WHERE id = ?", Boolean.class, bToA)).isTrue();
        assertThat(exists("posts", bPost)).isTrue();
        assertThat(exists("comments", bReply)).isTrue();
        assertThat(exists("comments", bComment)).isTrue();

        // A가 남의 글에 단 댓글 · 답글은 내용만 비우고 자리는 남는다(ADR-007). 답글 하나만큼 댓글 수가 준다
        assertThat(jdbc.queryForObject("SELECT status FROM comments WHERE id = ?", String.class, aComment)).isEqualTo("DELETED");
        assertThat(jdbc.queryForObject("SELECT content FROM comments WHERE id = ?", String.class, aReply)).isNull();
        assertThat(count("SELECT comment_count FROM posts WHERE id = ?", bPost)).isEqualTo(3);
        assertThat(count("SELECT like_count FROM posts WHERE id = ?", bPost)).isZero();

        // A의 사진은 이제 아무 데도 안 걸려 있어 다음 새벽 정리(ADR-078) 대상이 되고, B의 아카이브에 올린 것은 남는다
        assertThat(count("SELECT count(*) FROM archive_items WHERE media_id = ?", aPhoto)).isZero();
        assertThat(count("SELECT count(*) FROM archive_items WHERE media_id = ?", aPhotoInB)).isEqualTo(1);
    }

    @Test
    @DisplayName("아직 30일이 안 된 탈퇴 회원의 기록은 건드리지 않는다")
    void 유예_중에는_지우지_않는다() {
        withdrawA(10);
        Long trip = id("INSERT INTO trips (user_id, title, start_date, end_date) VALUES (?, '여행', current_date, current_date) RETURNING id", a);

        int processed = authService.anonymizeExpiredWithdrawals(LocalDateTime.now());

        assertThat(processed).isZero();
        assertThat(exists("trips", trip)).isTrue();
    }
}
