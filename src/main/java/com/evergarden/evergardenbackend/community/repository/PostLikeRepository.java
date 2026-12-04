package com.evergarden.evergardenbackend.community.repository;

import com.evergarden.evergardenbackend.community.entity.PostLike;
import com.evergarden.evergardenbackend.community.entity.PostLikeId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostLikeRepository extends JpaRepository<PostLike, PostLikeId> {

    /**
     * 내가 좋아요한 게시물을 최근 순으로(COMM-08). 좋아요한 뒤 삭제된 게시물은 뺀다 —
     * {@code post_likes} 행은 그대로 있지만 {@code posts.status}로 걸러낸다.
     */
    @Query("""
            SELECT pl FROM PostLike pl JOIN FETCH pl.post p
            WHERE pl.user.id = :userId
              AND p.status = com.evergarden.evergardenbackend.community.entity.PostStatus.ACTIVE
            ORDER BY pl.createdAt DESC
            """)
    Page<PostLike> findActiveLikedByUser(@Param("userId") Long userId, Pageable pageable);

    /**
     * 좋아요 취소(COMM-19). 지운 행 수를 돌려준다 — 0이면 좋아요하지 않은 것.
     *
     * <p>{@code deleteById}를 쓰면 안 된다. {@link PostLike#isNew()}가 항상 {@code true}라
     * Spring Data의 {@code delete()}가 "아직 저장 안 된 엔티티"로 보고 아무것도 하지 않는다
     * (실전에서 확인 — 좋아요 수만 줄고 행은 남아 다시 열면 하트가 채워져 있었다).
     * 존재 확인 없이 바로 지우고 지운 수로 판단하므로 동시 취소에서도 한 번만 줄어든다.
     */
    @Modifying(flushAutomatically = true)
    @Query("DELETE FROM PostLike pl WHERE pl.id = :id")
    int deleteLike(@Param("id") PostLikeId id);
}
