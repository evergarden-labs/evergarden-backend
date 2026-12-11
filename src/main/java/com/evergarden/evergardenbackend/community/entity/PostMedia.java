package com.evergarden.evergardenbackend.community.entity;

import com.evergarden.evergardenbackend.media.entity.Media;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 게시물에 직접 붙인 사진(ADR-080).
 *
 * <p>게시물 행이 지워지면 이 연결도 함께 사라지지만 {@link Media} 자체는 남는다 —
 * 같은 사진을 아카이브에서도 쓸 수 있어서다({@code TimeCapsuleMedia}와 같다).
 */
@Entity
@Getter
@Table(name = "post_media")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostMedia {

    @EmbeddedId
    private PostMediaId id;

    @MapsId("postId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "post_id", nullable = false)
    private Post post;

    @MapsId("mediaId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "media_id", nullable = false)
    private Media media;

    @Column(name = "sort_order", nullable = false)
    private short sortOrder;

    public PostMedia(Post post, Media media, short sortOrder) {
        this.id = new PostMediaId(post.getId(), media.getId());
        this.post = post;
        this.media = media;
        this.sortOrder = sortOrder;
    }
}
