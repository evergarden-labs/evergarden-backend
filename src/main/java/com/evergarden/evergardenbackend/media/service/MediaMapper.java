package com.evergarden.evergardenbackend.media.service;

import com.evergarden.evergardenbackend.media.dto.MediaResponse;
import com.evergarden.evergardenbackend.media.entity.Media;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * {@link Media} 응답 변환을 이 클래스 하나로 모은다. {@code url}·{@code thumbnailUrl}이
 * 조회 시점에 발급하는 presigned GET이라(ADR-056), 아카이브처럼 미디어를 함께 반환하는
 * 다른 도메인도 이 변환을 그대로 재사용해야 presign 로직이 두 곳에 흩어지지 않는다.
 */
@Component
@RequiredArgsConstructor
public class MediaMapper {

    private final MediaStorageService storageService;

    public MediaResponse toResponse(Media media) {
        String url = storageService.presignDownload(media.getStorageKey());
        String thumbnailUrl = media.getThumbnailKey() != null
                ? storageService.presignDownload(media.getThumbnailKey())
                : null;
        return MediaResponse.of(media, url, thumbnailUrl);
    }

    /**
     * 프로필 사진처럼 {@link Media} 하나를 URL 하나로만 보여줄 때 쓴다(ADR-068).
     * {@code media}가 없으면(기본 이미지) {@code null}. 썸네일이 있으면 그걸 우선한다 —
     * 프로필 사진은 항상 작게 보여주고, 썸네일 생성이 실패했을 수도 있어서다(ADR-023).
     */
    public String presignProfileUrl(Media media) {
        if (media == null) {
            return null;
        }
        String key = media.getThumbnailKey() != null ? media.getThumbnailKey() : media.getStorageKey();
        return storageService.presignDownload(key);
    }
}
