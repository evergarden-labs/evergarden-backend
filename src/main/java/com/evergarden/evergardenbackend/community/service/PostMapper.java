package com.evergarden.evergardenbackend.community.service;

import com.evergarden.evergardenbackend.archive.dto.ArchiveSummary;
import com.evergarden.evergardenbackend.community.dto.Author;
import com.evergarden.evergardenbackend.community.dto.PostDetail;
import com.evergarden.evergardenbackend.community.dto.PostSummary;
import com.evergarden.evergardenbackend.community.entity.Post;
import com.evergarden.evergardenbackend.community.entity.ShareType;
import com.evergarden.evergardenbackend.media.dto.MediaResponse;
import com.evergarden.evergardenbackend.media.service.MediaMapper;
import com.evergarden.evergardenbackend.place.dto.RegionSummary;
import com.evergarden.evergardenbackend.place.entity.Region;
import com.evergarden.evergardenbackend.trip.dto.TripSummary;
import com.evergarden.evergardenbackend.user.entity.User;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** {@link Post} 응답 변환. 목록은 {@link PostSummary}, 상세는 {@link PostDetail}. */
@Component
@RequiredArgsConstructor
public class PostMapper {

    private final MediaMapper mediaMapper;

    public PostSummary toSummary(Post post, List<Region> regions, String thumbnailUrl, boolean likedByMe) {
        return new PostSummary(
                post.getId(), authorOf(post.getAuthor()), post.getContent(), thumbnailUrl,
                post.getLikeCount(), post.getCommentCount(), likedByMe,
                regions.stream().map(RegionSummary::of).toList(), post.getCreatedAt());
    }

    public PostDetail toDetail(Post post, List<Region> regions, String thumbnailUrl, boolean likedByMe,
                               TripSummary sharedCourse, ArchiveSummary sharedArchive, List<MediaResponse> media) {
        return new PostDetail(
                post.getId(), authorOf(post.getAuthor()), post.getContent(), thumbnailUrl,
                post.getLikeCount(), post.getCommentCount(), likedByMe,
                regions.stream().map(RegionSummary::of).toList(), post.getCreatedAt(),
                post.getShareType(), sharedCourse, sharedArchive, deletedShare(post), post.getUpdatedAt(), media);
    }

    private Author authorOf(User user) {
        return Author.of(user, mediaMapper.presignProfileUrl(user.getProfileMedia()));
    }

    private List<ShareType> deletedShare(Post post) {
        List<ShareType> deleted = new ArrayList<>();
        if (post.isSharedTripMissing()) {
            deleted.add(ShareType.COURSE);
        }
        if (post.isSharedArchiveMissing()) {
            deleted.add(ShareType.ARCHIVE);
        }
        return deleted;
    }
}
