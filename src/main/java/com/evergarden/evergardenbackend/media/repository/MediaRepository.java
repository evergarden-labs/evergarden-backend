package com.evergarden.evergardenbackend.media.repository;

import com.evergarden.evergardenbackend.media.entity.Media;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MediaRepository extends JpaRepository<Media, Long> {

    /**
     * 아무 데서도 쓰지 않는 미디어 id(ADR-078). 아카이브 · 타임캡슐 · 게시물 · 프로필 사진
     * 어디에도 걸려 있지 않고, 만든 지 {@code graceHours}시간이 지난 것만 고른다.
     * 완료 처리하지 않은 PENDING도 포함한다 — 업로드가 끊긴 채 버려진 것이다.
     *
     * <p>기준 시각을 DB의 {@code now()}로 잡아 앱 서버와 DB의 시간대 차이를 신경 쓰지 않는다.
     */
    @Query(value = """
            SELECT m.id FROM media m
            WHERE m.created_at < now() - make_interval(hours => :graceHours)
              AND NOT EXISTS (SELECT 1 FROM archive_items ai WHERE ai.media_id = m.id)
              AND NOT EXISTS (SELECT 1 FROM time_capsule_media tcm WHERE tcm.media_id = m.id)
              AND NOT EXISTS (SELECT 1 FROM post_media pm WHERE pm.media_id = m.id)
              AND NOT EXISTS (SELECT 1 FROM users u WHERE u.profile_media_id = m.id)
            ORDER BY m.id
            LIMIT :limit
            """, nativeQuery = true)
    List<Long> findUnusedIds(@Param("graceHours") int graceHours, @Param("limit") int limit);
}
