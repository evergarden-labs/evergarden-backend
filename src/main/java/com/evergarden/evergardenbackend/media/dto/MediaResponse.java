package com.evergarden.evergardenbackend.media.dto;

import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaStatus;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 명세의 {@code Media} 스키마. {@code url}·{@code thumbnailUrl}은 엔티티에 저장된 값이 아니라
 * 조회 시점에 발급한 presigned GET URL이다(ADR-056) — 그래서 엔티티가 아니라
 * 이 값들을 인자로 받는 {@link #of}로만 만든다.
 */
public record MediaResponse(
        Long mediaId,
        MediaStatus status,
        MediaType type,
        String url,
        String thumbnailUrl,
        Integer width,
        Integer height,
        Integer durationMs,
        Long sizeBytes,
        LocalDateTime takenAt,
        BigDecimal lat,
        BigDecimal lng,
        LocalDateTime createdAt) {

    public static MediaResponse of(Media media, String url, String thumbnailUrl) {
        return new MediaResponse(
                media.getId(), media.getStatus(), media.getType(), url, thumbnailUrl,
                media.getWidth(), media.getHeight(), media.getDurationMs(), media.getSizeBytes(),
                media.getTakenAt(), media.getLat(), media.getLng(), media.getCreatedAt());
    }

    /**
     * 촬영 위치(lat·lng)를 뺀 사본. 게시물로 공개된 아카이브를 남이 볼 때(COMM-03) 쓴다 —
     * 사진은 공개했어도 찍은 곳의 정확한 좌표(집 근처 등)까지 내보내지 않으려는 것이다.
     */
    public MediaResponse withoutLocation() {
        return new MediaResponse(mediaId, status, type, url, thumbnailUrl, width, height, durationMs,
                sizeBytes, takenAt, null, null, createdAt);
    }
}
