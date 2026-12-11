package com.evergarden.evergardenbackend.media;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import com.evergarden.evergardenbackend.media.service.MediaCleanupService;
import com.evergarden.evergardenbackend.media.service.MediaStorageService;
import com.evergarden.evergardenbackend.support.IntegrationTest;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * 안 쓰는 미디어 정리(ADR-078)가 실제 PostgreSQL에서 맞는 행만 고르는지 확인한다.
 * S3만 목으로 둔다({@link MediaIntegrationTest}와 같은 이유).
 *
 * <p>{@code @Transactional}로 롤백한다. 고르는 쿼리의 기준 시각 {@code now()}는 트랜잭션 시작
 * 시각이라, 테스트 안에서 막 넣은 행은 "방금 만든 것"으로 남는다 — 오래된 행은
 * {@code created_at}을 직접 하루 넘게 당겨서 만든다.
 */
@Transactional
class MediaCleanupIntegrationTest extends IntegrationTest {

    @Autowired MediaCleanupService cleanupService;
    @Autowired MediaRepository mediaRepository;
    @Autowired UserRepository userRepository;
    @Autowired JdbcTemplate jdbc;

    @MockitoBean MediaStorageService storageService;

    Long userId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(User.builder().nickname("정리테스터").build()).getId();
    }

    private Long media(String key, String thumbnailKey, String status, int hoursAgo) {
        return jdbc.queryForObject("""
                INSERT INTO media (user_id, status, type, storage_key, thumbnail_key, created_at)
                VALUES (?, ?, 'IMAGE', ?, ?, now() - make_interval(hours => ?)) RETURNING id
                """, Long.class, userId, status, key, thumbnailKey, hoursAgo);
    }

    private void putInArchive(Long mediaId) {
        Long archiveId = jdbc.queryForObject("""
                INSERT INTO archives (owner_user_id, title, theme, design_key)
                VALUES (?, '정리 테스트', 'ALBUM', 'cover_forest') RETURNING id
                """, Long.class, userId);
        jdbc.update("""
                INSERT INTO archive_items (archive_id, media_id, sort_order, layout)
                VALUES (?, ?, 1, '{"x":0.1,"y":0.1,"width":0.5,"height":0.3,"rotation":0}'::jsonb)
                """, archiveId, mediaId);
    }

    private void putInCapsule(Long mediaId) {
        Long capsuleId = jdbc.queryForObject("""
                INSERT INTO time_capsules (user_id, sender_id, title, content, unlock_type, unlock_date)
                VALUES (?, ?, '정리 테스트', '내용', 'DATE', current_date + 30) RETURNING id
                """, Long.class, userId, userId);
        jdbc.update("INSERT INTO time_capsule_media (capsule_id, media_id, sort_order) VALUES (?, ?, 1)",
                capsuleId, mediaId);
    }

    private Long putInPost(Long mediaId) {
        Long postId = jdbc.queryForObject("""
                INSERT INTO posts (user_id, content, share_type) VALUES (?, '정리 테스트', 'ARCHIVE') RETURNING id
                """, Long.class, userId);
        jdbc.update("INSERT INTO post_media (post_id, media_id, sort_order) VALUES (?, ?, 1)", postId, mediaId);
        return postId;
    }

    @Test
    @DisplayName("게시물에 붙인 사진은 남기고, 게시물 행이 지워지면 다음 정리 때 지워진다 (ADR-080)")
    void 게시물_사진() {
        Long photo = media("media/t/post.jpg", null, "READY", 30);
        Long postId = putInPost(photo);
        cleanupService.deleteUnused();
        assertThat(mediaRepository.existsById(photo)).isTrue();

        jdbc.update("DELETE FROM posts WHERE id = ?", postId); // 탈퇴 정리(ADR-079)와 같은 행 삭제 — 연결은 CASCADE
        cleanupService.deleteUnused();

        assertThat(mediaRepository.existsById(photo)).isFalse();
    }

    @Test
    @DisplayName("하루 넘게 아무 데도 안 쓴 것만 지우고, 아카이브 · 타임캡슐 · 프로필에 걸린 것과 막 올린 것은 남긴다")
    void 안_쓰는_것만_지운다() {
        Long unused = media("media/t/unused.jpg", "media/t/unused_thumb.jpg", "READY", 30);
        Long abandoned = media("media/t/abandoned.jpg", null, "PENDING", 30);
        Long fresh = media("media/t/fresh.jpg", null, "READY", 1);
        Long inArchive = media("media/t/archive.jpg", null, "READY", 30);
        Long inCapsule = media("media/t/capsule.jpg", null, "READY", 30);
        Long profile = media("media/t/profile.jpg", null, "READY", 30);
        putInArchive(inArchive);
        putInCapsule(inCapsule);
        jdbc.update("UPDATE users SET profile_media_id = ? WHERE id = ?", profile, userId);

        cleanupService.deleteUnused();

        assertThat(mediaRepository.existsById(unused)).isFalse();
        assertThat(mediaRepository.existsById(abandoned)).isFalse();
        assertThat(mediaRepository.existsById(fresh)).isTrue();
        assertThat(mediaRepository.existsById(inArchive)).isTrue();
        assertThat(mediaRepository.existsById(inCapsule)).isTrue();
        assertThat(mediaRepository.existsById(profile)).isTrue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<String>> keys = ArgumentCaptor.forClass(List.class);
        verify(storageService, atLeastOnce()).delete(keys.capture());
        List<String> sent = keys.getAllValues().stream().flatMap(List::stream).toList();
        assertThat(sent).contains("media/t/unused.jpg", "media/t/unused_thumb.jpg", "media/t/abandoned.jpg")
                .doesNotContain("media/t/fresh.jpg", "media/t/archive.jpg", "media/t/capsule.jpg", "media/t/profile.jpg");
    }

    @Test
    @DisplayName("아카이브에서 뺀 사진은 다음 정리 때 지워진다")
    void 아카이브에서_빼면_지워진다() {
        Long photo = media("media/t/removed.jpg", null, "READY", 30);
        putInArchive(photo);
        cleanupService.deleteUnused();
        assertThat(mediaRepository.existsById(photo)).isTrue();

        jdbc.update("DELETE FROM archive_items WHERE media_id = ?", photo);
        cleanupService.deleteUnused();

        assertThat(mediaRepository.existsById(photo)).isFalse();
        verify(storageService, atLeastOnce()).delete(anyList());
    }
}
