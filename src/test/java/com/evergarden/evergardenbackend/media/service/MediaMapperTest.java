package com.evergarden.evergardenbackend.media.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.evergarden.evergardenbackend.media.entity.Media;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** {@code presignProfileUrl()}(ADR-068)을 확인한다. */
class MediaMapperTest {

    private final MediaStorageService storageService = mock(MediaStorageService.class);
    private final MediaMapper mapper = new MediaMapper(storageService);

    @Test
    @DisplayName("media가 없으면(기본 이미지) null")
    void media_없음() {
        assertThat(mapper.presignProfileUrl(null)).isNull();
    }

    @Test
    @DisplayName("썸네일이 있으면 썸네일 키로 presign한다")
    void 썸네일_있음() {
        Media media = mock(Media.class);
        given(media.getThumbnailKey()).willReturn("thumb-key");
        given(storageService.presignDownload("thumb-key")).willReturn("https://thumb-url");

        assertThat(mapper.presignProfileUrl(media)).isEqualTo("https://thumb-url");
    }

    @Test
    @DisplayName("썸네일이 없으면(생성 실패 등) 원본 키로 presign한다")
    void 썸네일_없음_원본으로() {
        Media media = mock(Media.class);
        given(media.getThumbnailKey()).willReturn(null);
        given(media.getStorageKey()).willReturn("original-key");
        given(storageService.presignDownload("original-key")).willReturn("https://original-url");

        assertThat(mapper.presignProfileUrl(media)).isEqualTo("https://original-url");
    }
}
