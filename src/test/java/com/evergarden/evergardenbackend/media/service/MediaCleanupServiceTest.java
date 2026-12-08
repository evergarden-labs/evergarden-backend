package com.evergarden.evergardenbackend.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;

import java.util.List;
import java.util.stream.LongStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 안 쓰는 미디어 정리(ADR-078)의 순서와 실패 처리를 확인한다. 어떤 행을 고르는지는 통합 테스트가 본다 */
class MediaCleanupServiceTest {

    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final MediaStorageService storageService = mock(MediaStorageService.class);
    private final MediaCleanupService service = new MediaCleanupService(mediaRepository, storageService);

    private static Media media(long id, String key, String thumbnailKey) {
        Media media = Media.builder().type(MediaType.IMAGE).storageKey(key).build();
        ReflectionTestUtils.setField(media, "id", id);
        ReflectionTestUtils.setField(media, "thumbnailKey", thumbnailKey);
        return media;
    }

    @Test
    @DisplayName("원본 · 썸네일을 S3에서 지운 뒤 DB 행을 지운다")
    void 원본과_썸네일을_지우고_행을_지운다() {
        given(mediaRepository.findUnusedIds(MediaCleanupService.GRACE_HOURS, MediaCleanupService.BATCH_SIZE))
                .willReturn(List.of(1L, 2L));
        given(mediaRepository.findAllById(List.of(1L, 2L)))
                .willReturn(List.of(media(1, "media/1/a.jpg", "media/1/a_thumb.jpg"), media(2, "media/1/b.mp4", null)));

        int deleted = service.deleteUnused();

        assertThat(deleted).isEqualTo(2);
        verify(storageService).delete(List.of("media/1/a.jpg", "media/1/a_thumb.jpg", "media/1/b.mp4"));
        verify(mediaRepository).deleteAllByIdInBatch(List.of(1L, 2L));
    }

    @Test
    @DisplayName("지울 게 없으면 S3를 부르지 않는다")
    void 없으면_아무것도_안_한다() {
        given(mediaRepository.findUnusedIds(MediaCleanupService.GRACE_HOURS, MediaCleanupService.BATCH_SIZE))
                .willReturn(List.of());

        assertThat(service.deleteUnused()).isZero();
        verify(storageService, never()).delete(anyList());
    }

    @Test
    @DisplayName("S3 삭제가 실패하면 DB 행을 남기고 멈춘다 — 다음 날 다시 찾을 수 있게")
    void S3_실패면_DB_유지() {
        given(mediaRepository.findUnusedIds(MediaCleanupService.GRACE_HOURS, MediaCleanupService.BATCH_SIZE))
                .willReturn(List.of(1L));
        given(mediaRepository.findAllById(List.of(1L))).willReturn(List.of(media(1, "media/1/a.jpg", null)));
        willThrow(new IllegalStateException("S3 객체 삭제 실패")).given(storageService).delete(anyList());

        assertThat(service.deleteUnused()).isZero();
        verify(mediaRepository, never()).deleteAllByIdInBatch(anyList());
    }

    @Test
    @DisplayName("한 묶음이 꽉 차면 다음 묶음을 이어서 지운다")
    void 꽉_찬_묶음이면_이어서_지운다() {
        List<Long> full = LongStream.rangeClosed(1, MediaCleanupService.BATCH_SIZE).boxed().toList();
        given(mediaRepository.findUnusedIds(MediaCleanupService.GRACE_HOURS, MediaCleanupService.BATCH_SIZE))
                .willReturn(full, List.of(9999L));
        given(mediaRepository.findAllById(full))
                .willReturn(full.stream().map(id -> media(id, "media/1/" + id + ".jpg", null)).toList());
        given(mediaRepository.findAllById(List.of(9999L))).willReturn(List.of(media(9999, "media/1/last.jpg", null)));

        assertThat(service.deleteUnused()).isEqualTo(MediaCleanupService.BATCH_SIZE + 1);
        verify(mediaRepository).deleteAllByIdInBatch(full);
        verify(mediaRepository).deleteAllByIdInBatch(List.of(9999L));
    }
}
