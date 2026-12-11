package com.evergarden.evergardenbackend.community.repository;

import com.evergarden.evergardenbackend.community.entity.Post;
import com.evergarden.evergardenbackend.community.entity.PostMedia;
import com.evergarden.evergardenbackend.community.entity.PostMediaId;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PostMediaRepository extends JpaRepository<PostMedia, PostMediaId> {

    /** 게시물 상세(COMM-03)에 붙인 사진을 순서대로. */
    List<PostMedia> findByPostOrderBySortOrderAsc(Post post);

    /** 피드 썸네일 — 첫 장만. */
    Optional<PostMedia> findFirstByPostOrderBySortOrderAsc(Post post);

    /** 미디어 삭제(MEDIA-02) 전에 게시물에서 쓰이고 있는지 확인한다. */
    boolean existsByMedia_Id(Long mediaId);
}
