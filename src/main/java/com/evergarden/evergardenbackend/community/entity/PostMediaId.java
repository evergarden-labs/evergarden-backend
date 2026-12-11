package com.evergarden.evergardenbackend.community.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** {@link PostMedia}의 복합키. 같은 사진을 한 게시물에 두 번 붙이지 못하게 한다. */
@Getter
@Embeddable
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostMediaId implements Serializable {

    @Column(name = "post_id")
    private Long postId;

    @Column(name = "media_id")
    private Long mediaId;

    public PostMediaId(Long postId, Long mediaId) {
        this.postId = postId;
        this.mediaId = mediaId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof PostMediaId that)) return false;
        return Objects.equals(postId, that.postId) && Objects.equals(mediaId, that.mediaId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(postId, mediaId);
    }
}
