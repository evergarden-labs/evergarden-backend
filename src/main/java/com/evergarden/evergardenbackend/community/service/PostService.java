package com.evergarden.evergardenbackend.community.service;

import com.evergarden.evergardenbackend.archive.dto.ArchiveSummary;
import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveItem;
import com.evergarden.evergardenbackend.archive.repository.ArchiveItemRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.archive.service.ArchiveAccessGuard;
import com.evergarden.evergardenbackend.archive.service.ArchiveMapper;
import com.evergarden.evergardenbackend.community.dto.LikeResult;
import com.evergarden.evergardenbackend.community.dto.PostCreateRequest;
import com.evergarden.evergardenbackend.community.dto.PostDetail;
import com.evergarden.evergardenbackend.community.dto.PostSortType;
import com.evergarden.evergardenbackend.community.dto.PostSummary;
import com.evergarden.evergardenbackend.community.dto.PostUpdateRequest;
import com.evergarden.evergardenbackend.community.entity.Post;
import com.evergarden.evergardenbackend.community.entity.PostLike;
import com.evergarden.evergardenbackend.community.entity.PostLikeId;
import com.evergarden.evergardenbackend.community.entity.PostMedia;
import com.evergarden.evergardenbackend.community.entity.PostRegion;
import com.evergarden.evergardenbackend.community.entity.PostStatus;
import com.evergarden.evergardenbackend.community.entity.RegionSource;
import com.evergarden.evergardenbackend.community.entity.ShareType;
import com.evergarden.evergardenbackend.community.repository.PostLikeRepository;
import com.evergarden.evergardenbackend.community.repository.PostMediaRepository;
import com.evergarden.evergardenbackend.community.repository.PostRegionRepository;
import com.evergarden.evergardenbackend.community.repository.PostRepository;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.global.response.CursorMeta;
import com.evergarden.evergardenbackend.global.response.CursorPage;
import com.evergarden.evergardenbackend.global.util.CursorCodec;
import com.evergarden.evergardenbackend.media.dto.MediaResponse;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import com.evergarden.evergardenbackend.media.service.MediaMapper;
import com.evergarden.evergardenbackend.place.entity.Region;
import com.evergarden.evergardenbackend.place.repository.RegionRepository;
import com.evergarden.evergardenbackend.trip.dto.TripSummary;
import com.evergarden.evergardenbackend.trip.entity.Trip;
import com.evergarden.evergardenbackend.trip.entity.TripPlace;
import com.evergarden.evergardenbackend.trip.entity.TripRegion;
import com.evergarden.evergardenbackend.trip.repository.TripPlaceRepository;
import com.evergarden.evergardenbackend.trip.repository.TripRegionRepository;
import com.evergarden.evergardenbackend.trip.repository.TripRepository;
import com.evergarden.evergardenbackend.trip.service.TripAccessGuard;
import com.evergarden.evergardenbackend.trip.service.TripMapper;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 커뮤니티 게시물(COMM-01 이하). */
@Service
@RequiredArgsConstructor
@Transactional
public class PostService {

    private final PostRepository postRepository;
    private final PostRegionRepository postRegionRepository;
    private final PostLikeRepository postLikeRepository;
    private final PostMediaRepository postMediaRepository;
    private final MediaRepository mediaRepository;
    private final TripRepository tripRepository;
    private final ArchiveRepository archiveRepository;
    private final TripRegionRepository tripRegionRepository;
    private final TripPlaceRepository tripPlaceRepository;
    private final ArchiveItemRepository archiveItemRepository;
    private final RegionRepository regionRepository;
    private final UserRepository userRepository;
    private final TripAccessGuard tripAccessGuard;
    private final ArchiveAccessGuard archiveAccessGuard;
    private final PostAccessGuard postAccessGuard;
    private final TripMapper tripMapper;
    private final ArchiveMapper archiveMapper;
    private final PostMapper postMapper;
    private final MediaMapper mediaMapper;

    /**
     * 코스·아카이브·둘 다 중에서 공유할 대상을 골라 게시물을 올린다(COMM-04).
     *
     * <p>지역은 등록 시점에 스냅샷으로 굳힌다(ADR-003) — 코스를 공유하면 일정의 여행지와
     * 담긴 장소들의 지역을 자동으로 합치고, 코스 없이 아카이브만 공유하면
     * {@code regionCodes}를 직접 받는다.
     */
    public PostDetail create(Long userId, PostCreateRequest request) {
        if (request.tripId() == null && request.archiveId() == null) {
            throw new BusinessException(ErrorCode.INVALID_SHARE_TARGET);
        }

        Trip trip = null;
        List<TripPlace> tripPlaces = List.of();
        if (request.tripId() != null) {
            trip = tripRepository.findById(request.tripId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.TRIP_NOT_FOUND));
            tripAccessGuard.checkOwner(trip, userId);
            tripPlaces = tripPlaceRepository.findByTripOrderByDayNumberAscSortOrderAsc(trip);
        }

        Archive archive = null;
        if (request.archiveId() != null) {
            archive = archiveRepository.findById(request.archiveId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.ARCHIVE_NOT_FOUND));
            archiveAccessGuard.checkOwner(archive, userId);
        }

        List<Region> regions = resolveRegions(trip, tripPlaces, request.regionCodes());
        List<Media> photos = resolvePhotos(userId, request.mediaIds());

        Post post = Post.builder()
                .author(userRepository.getReferenceById(userId))
                .content(request.content())
                .shareType(shareType(trip, archive))
                .sharedTrip(trip)
                .sharedArchive(archive)
                .build();
        postRepository.save(post);

        RegionSource source = trip != null ? RegionSource.COURSE : RegionSource.MANUAL;
        postRegionRepository.saveAll(regions.stream().map(region -> new PostRegion(post, region, source)).toList());

        List<PostMedia> items = new ArrayList<>();
        for (int i = 0; i < photos.size(); i++) {
            items.add(new PostMedia(post, photos.get(i), (short) (i + 1)));
        }
        postMediaRepository.saveAll(items);

        return toDetail(post, regions, trip, tripPlaces, archive, userId);
    }

    /**
     * 게시물 상세를 조회한다(COMM-03·17). 소유자가 아니어도 누구나 볼 수 있다 —
     * {@code viewerId}는 접근 제어가 아니라 {@code likedByMe} 계산용이다.
     *
     * <p>원본 코스·아카이브가 삭제됐어도 게시물 자체는 살아 있으면 {@code 200}이다 —
     * {@code sharedCourse}·{@code sharedArchive}가 {@code null}이 되고 {@code deletedShare}에
     * 무엇이 사라졌는지 담긴다.
     */
    @Transactional(readOnly = true)
    public PostDetail get(Long viewerId, Long postId) {
        Post post = findActivePost(postId);
        return toDetail(post, viewerId);
    }

    /**
     * 게시물 본문만 고친다(COMM-05). 공유 대상과 지역 스냅샷은 바꿀 수 없다(ADR-045) —
     * 여기서 지역을 다시 계산하지 않고 이미 저장된 {@code PostRegion}을 그대로 읽는다.
     */
    public PostDetail update(Long userId, Long postId, PostUpdateRequest request) {
        Post post = findActivePost(postId);
        postAccessGuard.checkOwner(post, userId);

        post.updateContent(request.content());

        return toDetail(post, userId);
    }

    /**
     * 게시물을 지운다(COMM-06). 행을 지우지 않고 {@code status}만 바꾼다(ADR-007) —
     * 댓글이 달린 글을 물리 삭제하면 남의 기록까지 사라진다. 공유했던 코스·아카이브는
     * 건드리지 않는다 — 공유를 거둘 뿐 원본은 그대로다.
     */
    public void delete(Long userId, Long postId) {
        Post post = findActivePost(postId);
        postAccessGuard.checkOwner(post, userId);
        post.delete();
    }

    /**
     * 좋아요를 누른다(COMM-07). 중복 여부를 미리 확인하지 않고 바로 저장을 시도한 뒤
     * {@code (post_id, user_id)} 복합키 위반을 잡아 {@code ALREADY_LIKED}로 바꾼다 —
     * 미리 확인하면 동시 요청 사이에서 새어 나간다(ADR-006).
     */
    public LikeResult like(Long userId, Long postId) {
        Post post = findActivePost(postId);
        try {
            postLikeRepository.saveAndFlush(new PostLike(post, userRepository.getReferenceById(userId)));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.ALREADY_LIKED);
        }
        post.increaseLikeCount();
        return new LikeResult(post.getId(), post.getLikeCount(), true);
    }

    /** 좋아요를 취소한다(COMM-19). 행을 실제로 지우고 좋아요 수를 줄인다. */
    public LikeResult unlike(Long userId, Long postId) {
        Post post = findActivePost(postId);
        // 지운 행 수로 판단한다 — 확인 후 지우면 동시 취소 때 두 번 줄어든다
        if (postLikeRepository.deleteLike(new PostLikeId(postId, userId)) == 0) {
            throw new BusinessException(ErrorCode.NOT_LIKED);
        }
        post.decreaseLikeCount();
        return new LikeResult(post.getId(), post.getLikeCount(), false);
    }

    /** 내가 좋아요한 게시물을 최근 순으로(COMM-08). 좋아요한 뒤 삭제된 게시물은 뺀다. */
    @Transactional(readOnly = true)
    public Page<PostSummary> listMyLikedPosts(Long userId, Pageable pageable) {
        return postLikeRepository.findActiveLikedByUser(userId, pageable)
                .map(postLike -> toSummary(postLike.getPost(), userId));
    }

    /** 내가 작성한 게시물을 최신순으로(COMM-09). 삭제한 게시물은 뺀다. */
    @Transactional(readOnly = true)
    public Page<PostSummary> listMyPosts(Long userId, Pageable pageable) {
        return listUserPosts(userId, userId, pageable);
    }

    /**
     * 작성자의 게시물 목록(COMM-20). {@code listMyPosts}와 쿼리는 같지만, 글쓴이
     * ({@code authorId})와 보는 사람({@code viewerId})이 다를 수 있다 — {@code likedByMe}는
     * 보는 사람 기준으로 계산해야 해서 서로 구분한다.
     */
    @Transactional(readOnly = true)
    public Page<PostSummary> listUserPosts(Long authorId, Long viewerId, Pageable pageable) {
        findVisibleUser(authorId);
        return postRepository.findByAuthor_IdAndStatusOrderByCreatedAtDesc(authorId, PostStatus.ACTIVE, pageable)
                .map(post -> toSummary(post, viewerId));
    }

    private User findVisibleUser(Long userId) {
        return userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
    }

    /** 커뮤니티 전체 피드(COMM-01). */
    @Transactional(readOnly = true)
    public CursorPage<PostSummary> listPosts(Long viewerId, PostSortType sort, String cursor, int size) {
        return list(viewerId, null, sort, cursor, size);
    }

    /**
     * 지역별 피드(COMM-02). 코스에 포함됐거나 게시물에 직접 지정된 지역이 대상이고,
     * 판정은 {@code post_regions} 스냅샷으로 한다(ADR-003) — 원본 코스가 삭제돼도
     * 이 피드에서 사라지지 않는다.
     */
    @Transactional(readOnly = true)
    public CursorPage<PostSummary> listRegionPosts(Long viewerId, String regionCode, PostSortType sort,
                                                    String cursor, int size) {
        regionRepository.findById(regionCode)
                .orElseThrow(() -> new BusinessException(ErrorCode.REGION_NOT_FOUND));
        return list(viewerId, regionCode, sort, cursor, size);
    }

    private static final int POPULAR_WINDOW_DAYS = 30;

    private CursorPage<PostSummary> list(Long viewerId, String regionCode, PostSortType sort, String cursor, int size) {
        boolean popular = sort == PostSortType.POPULAR;
        List<Post> fetched = popular ? fetchPopular(regionCode, cursor, size) : fetchLatest(regionCode, cursor, size);

        boolean hasNext = fetched.size() > size;
        List<Post> page = hasNext ? fetched.subList(0, size) : fetched;
        List<PostSummary> summaries = page.stream().map(post -> toSummary(post, viewerId)).toList();

        CursorMeta meta = !hasNext ? CursorMeta.last()
                : popular ? CursorMeta.of(encodePopularCursor(page.get(page.size() - 1)))
                          : CursorMeta.of(CursorCodec.encode(page.get(page.size() - 1).getId()));
        return new CursorPage<>(summaries, meta);
    }

    private List<Post> fetchLatest(String regionCode, String cursor, int size) {
        Long cursorId = CursorCodec.decode(cursor);
        return postRepository.findLatest(regionCode, cursorId, PageRequest.of(0, size + 1));
    }

    private List<Post> fetchPopular(String regionCode, String cursor, int size) {
        PopularCursor decoded = decodePopularCursor(cursor);
        LocalDateTime since = LocalDateTime.now().minusDays(POPULAR_WINDOW_DAYS);
        Integer cursorLikeCount = decoded == null ? null : decoded.likeCount();
        Long cursorId = decoded == null ? null : decoded.id();
        return postRepository.findPopular(regionCode, since, cursorLikeCount, cursorId, PageRequest.of(0, size + 1));
    }

    /**
     * 인기 피드 커서. {@code (likeCount, id)} 두 값을 같이 실어야 한다 — 정렬 기준과
     * 다른 값 하나만 커서로 쓰면 좋아요 수가 같은 게시물들 사이에서 항목이
     * 통째로 빠질 수 있다(키셋 페이지네이션의 일반적 함정).
     */
    private record PopularCursor(int likeCount, Long id) {
    }

    private String encodePopularCursor(Post post) {
        String raw = post.getLikeCount() + "_" + post.getId();
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private PopularCursor decodePopularCursor(String cursor) {
        if (cursor == null) {
            return null;
        }
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("_", 2);
            return new PopularCursor(Integer.parseInt(parts[0]), Long.valueOf(parts[1]));
        } catch (RuntimeException e) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    private Post findActivePost(Long postId) {
        return postRepository.findById(postId)
                .filter(p -> !p.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
    }

    private ShareType shareType(Trip trip, Archive archive) {
        if (trip != null && archive != null) {
            return ShareType.BOTH;
        }
        return trip != null ? ShareType.COURSE : ShareType.ARCHIVE;
    }

    private List<Region> resolveRegions(Trip trip, List<TripPlace> tripPlaces, List<String> regionCodes) {
        if (trip != null) {
            Map<String, Region> byCode = new LinkedHashMap<>();
            for (Region region : tripRegions(trip)) {
                byCode.put(region.getCode(), region);
            }
            for (TripPlace tripPlace : tripPlaces) {
                Region region = tripPlace.getPlace().getRegion();
                byCode.put(region.getCode(), region);
            }
            return List.copyOf(byCode.values());
        }
        if (regionCodes == null || regionCodes.isEmpty()) {
            throw new BusinessException(ErrorCode.REGION_REQUIRED);
        }
        List<Region> regions = new ArrayList<>();
        for (String code : regionCodes) {
            regions.add(regionRepository.findById(code)
                    .orElseThrow(() -> new BusinessException(ErrorCode.REGION_NOT_FOUND)));
        }
        return regions;
    }

    private List<Region> tripRegions(Trip trip) {
        return tripRegionRepository.findByTrip(trip).stream().map(TripRegion::getRegion).toList();
    }

    private PostDetail toDetail(Post post, List<Region> regions, Trip trip, List<TripPlace> tripPlaces,
                                Archive archive, Long viewerId) {
        TripSummary sharedCourse = trip == null ? null
                : tripMapper.toSummary(trip, tripRegions(trip), tripPlaces, linkedArchiveId(trip));
        ArchiveSummary sharedArchive = archive == null ? null
                : archiveMapper.toSummary(archive, (int) archiveItemRepository.countByArchive(archive), viewerId);

        // 게시물로 공개된 사진이라 찍은 곳의 좌표는 내보내지 않는다(아카이브 공개와 같은 이유)
        List<MediaResponse> media = postMediaRepository.findByPostOrderBySortOrderAsc(post).stream()
                .map(item -> mediaMapper.toResponse(item.getMedia()).withoutLocation())
                .toList();
        String thumbnailUrl = media.isEmpty() ? thumbnailUrl(archive, tripPlaces) : previewUrl(media.get(0));

        return postMapper.toDetail(post, regions, thumbnailUrl,
                likedByMe(post, viewerId), sharedCourse, sharedArchive, media);
    }

    /**
     * 이미 저장된 게시물의 상세를 다시 조립한다. {@code create()}와 달리 트립·아카이브·
     * 지역을 요청이 아니라 {@link Post}에 이미 걸려 있는 연관관계와 {@code post_regions}에서
     * 읽는다 — 수정 시점에 지역을 다시 계산하지 않기 위해서다(ADR-045).
     */
    private PostDetail toDetail(Post post, Long viewerId) {
        Trip trip = post.getSharedTrip();
        Archive archive = post.getSharedArchive();
        List<TripPlace> tripPlaces = trip == null ? List.of()
                : tripPlaceRepository.findByTripOrderByDayNumberAscSortOrderAsc(trip);
        List<Region> regions = postRegionRepository.findByPost(post).stream()
                .map(PostRegion::getRegion).toList();

        return toDetail(post, regions, trip, tripPlaces, archive, viewerId);
    }

    /**
     * 목록에 쓸 요약을 조립한다. {@code listMyLikedPosts} 같은 목록 오퍼레이션이 쓴다.
     *
     * <p>페이지 크기만큼(최대 50건) 항목마다 지역·트립장소·좋아요 여부를 따로 조회한다 —
     * 개인 규모에서는 괜찮지만, 사용자당 게시물이 아주 많아지면 그때 다시 봐야 한다
     * ({@code TripService.list()}와 같은 이유).
     */
    private PostSummary toSummary(Post post, Long viewerId) {
        Trip trip = post.getSharedTrip();
        Archive archive = post.getSharedArchive();
        List<TripPlace> tripPlaces = trip == null ? List.of()
                : tripPlaceRepository.findByTripOrderByDayNumberAscSortOrderAsc(trip);
        List<Region> regions = postRegionRepository.findByPost(post).stream()
                .map(PostRegion::getRegion).toList();

        String thumbnailUrl = postMediaRepository.findFirstByPostOrderBySortOrderAsc(post)
                .map(first -> previewUrl(mediaMapper.toResponse(first.getMedia())))
                .orElseGet(() -> thumbnailUrl(archive, tripPlaces));

        return postMapper.toSummary(post, regions, thumbnailUrl, likedByMe(post, viewerId));
    }

    private boolean likedByMe(Post post, Long viewerId) {
        return postLikeRepository.existsById(new PostLikeId(post.getId(), viewerId));
    }

    private Long linkedArchiveId(Trip trip) {
        return archiveRepository.findByTrip_Id(trip.getId()).map(Archive::getId).orElse(null);
    }

    /**
     * 게시물에 붙인 사진이 없을 때의 썸네일 — 공유한 아카이브의 대표 사진, 없으면 코스 첫 장소의 이미지.
     * 붙인 사진이 있으면 그 첫 장이 먼저다(ADR-080).
     */
    private String thumbnailUrl(Archive archive, List<TripPlace> tripPlaces) {
        if (archive != null) {
            String coverImageUrl = archiveCoverImageUrl(archive);
            if (coverImageUrl != null) {
                return coverImageUrl;
            }
        }
        return tripPlaces.isEmpty() ? null : tripPlaces.get(0).getPlace().getThumbnailUrl();
    }

    private String archiveCoverImageUrl(Archive archive) {
        ArchiveItem cover = archive.getCoverItem();
        if (cover == null) {
            return null;
        }
        return previewUrl(mediaMapper.toResponse(cover.getMedia()));
    }

    /** 썸네일이 있으면 썸네일, 없으면 원본 ({@code TripMapper.thumbnailUrl()}과 같은 우선순위). */
    private static String previewUrl(MediaResponse media) {
        return media.thumbnailUrl() != null ? media.thumbnailUrl() : media.url();
    }

    /**
     * 게시물에 붙일 사진을 확인한다(ADR-080). 내가 올려 {@code READY}가 된 것만 받고, 아니면
     * {@code MEDIA_NOT_FOUND}다 — 타임캡슐과 같이 남의 미디어라는 걸 따로 알리지 않는다.
     * 영상은 받지 않는다({@code INVALID_MEDIA_FORMAT}). 중복은 하나로 본다
     * ({@code PostMedia}가 복합키라서, {@code TimeCapsuleService.resolveMedia()}와 같은 이유).
     */
    private List<Media> resolvePhotos(Long userId, List<Long> mediaIds) {
        if (mediaIds == null || mediaIds.isEmpty()) {
            return List.of();
        }
        List<Long> distinctIds = mediaIds.stream().distinct().toList();
        Map<Long, Media> byId = mediaRepository.findAllById(distinctIds).stream()
                .collect(Collectors.toMap(Media::getId, m -> m));
        List<Media> photos = new ArrayList<>();
        for (Long mediaId : distinctIds) {
            Media found = byId.get(mediaId);
            if (found == null || !found.isReady() || !found.isUploadedBy(userId)) {
                throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND);
            }
            if (found.getType() != MediaType.IMAGE) {
                throw new BusinessException(ErrorCode.INVALID_MEDIA_FORMAT);
            }
            photos.add(found);
        }
        return photos;
    }
}
