package com.evergarden.evergardenbackend.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 프로필 사진용 Media 소유·READY 검증(ADR-068)을 확인한다. */
class ProfileMediaResolverTest {

    private static final Long USER_ID = 1L;
    private static final Long MEDIA_ID = 10L;

    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final ProfileMediaResolver resolver = new ProfileMediaResolver(mediaRepository);

    @Test
    @DisplayName("mediaId가 null이면 null을 그대로 돌려준다 — 바꾸지 않는다는 뜻이다")
    void mediaId_없으면_null() {
        Media result = resolver.resolve(USER_ID, null);

        assertThat(result).isNull();
    }

    @Test
    @DisplayName("없는 mediaId면 MEDIA_NOT_FOUND")
    void 없는_미디어() {
        given(mediaRepository.findById(MEDIA_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> resolver.resolve(USER_ID, MEDIA_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.MEDIA_NOT_FOUND);
    }

    @Test
    @DisplayName("아직 업로드가 안 끝난(READY 아님) 미디어면 MEDIA_NOT_FOUND")
    void 업로드_미완료() {
        Media media = mock(Media.class);
        given(media.isReady()).willReturn(false);
        given(mediaRepository.findById(MEDIA_ID)).willReturn(Optional.of(media));

        assertThatThrownBy(() -> resolver.resolve(USER_ID, MEDIA_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.MEDIA_NOT_FOUND);
    }

    @Test
    @DisplayName("남이 올린 미디어면 NOT_RESOURCE_OWNER")
    void 남의_미디어() {
        Media media = mock(Media.class);
        given(media.isReady()).willReturn(true);
        given(media.isUploadedBy(USER_ID)).willReturn(false);
        given(mediaRepository.findById(MEDIA_ID)).willReturn(Optional.of(media));

        assertThatThrownBy(() -> resolver.resolve(USER_ID, MEDIA_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_RESOURCE_OWNER);
    }

    @Test
    @DisplayName("영상이면 INVALID_MEDIA_FORMAT — 프로필 사진은 영상으로 못 지정한다")
    void 영상은_거절() {
        Media media = mock(Media.class);
        given(media.isReady()).willReturn(true);
        given(media.isUploadedBy(USER_ID)).willReturn(true);
        given(media.getType()).willReturn(MediaType.VIDEO);
        given(mediaRepository.findById(MEDIA_ID)).willReturn(Optional.of(media));

        assertThatThrownBy(() -> resolver.resolve(USER_ID, MEDIA_ID))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_MEDIA_FORMAT);
    }

    @Test
    @DisplayName("내가 올렸고 READY고 이미지면 그 Media를 그대로 돌려준다")
    void 정상() {
        Media media = mock(Media.class);
        given(media.isReady()).willReturn(true);
        given(media.isUploadedBy(USER_ID)).willReturn(true);
        given(media.getType()).willReturn(MediaType.IMAGE);
        given(mediaRepository.findById(MEDIA_ID)).willReturn(Optional.of(media));

        Media result = resolver.resolve(USER_ID, MEDIA_ID);

        assertThat(result).isSameAs(media);
    }
}
