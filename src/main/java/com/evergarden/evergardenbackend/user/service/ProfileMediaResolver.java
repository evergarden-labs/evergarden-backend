package com.evergarden.evergardenbackend.user.service;

import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 프로필 사진으로 쓸 {@link Media}를 찾아 검증한다(ADR-068). {@code completeOnboarding}
 * (ONB-01)·{@code updateMyProfile}(MY-02)이 같은 검증을 하므로 공유한다 —
 * {@code ArchiveItemService.addItems()}의 소유·READY 검증과 같은 패턴이다.
 *
 * <p>영상은 프로필로 쓸 수 없다 — {@code type}이 {@code IMAGE}가 아니면
 * {@code INVALID_MEDIA_FORMAT}이다(기존 업로드 형식 검증 코드를 재사용한다).
 */
@Component
@RequiredArgsConstructor
public class ProfileMediaResolver {

    private final MediaRepository mediaRepository;

    /** {@code mediaId}가 {@code null}이면 {@code null}을 그대로 돌려준다 — 바꾸지 않는다는 뜻이다. */
    public Media resolve(Long userId, Long mediaId) {
        if (mediaId == null) {
            return null;
        }
        Media media = mediaRepository.findById(mediaId).orElse(null);
        // PENDING(업로드 미완료)인 것도 못 찾은 것과 같게 본다 — 아직 못 쓰는 상태이기는 마찬가지다
        if (media == null || !media.isReady()) {
            throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND);
        }
        if (!media.isUploadedBy(userId)) {
            throw new BusinessException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        if (media.getType() != MediaType.IMAGE) {
            throw new BusinessException(ErrorCode.INVALID_MEDIA_FORMAT);
        }
        return media;
    }
}
