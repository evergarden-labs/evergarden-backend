package com.evergarden.evergardenbackend.archive.dto;

import com.evergarden.evergardenbackend.archive.entity.ArchiveTheme;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * {@code PATCH /archives/{archiveId}}(ARCH-02)의 요청 본문. 보내지 않은 필드는 바뀌지 않는다.
 *
 * <p>{@code theme}을 보낼 때는 {@code designKey}도 함께 보내야 한다(ADR-071) — 서버가
 * 테마 변경에 맞춰 디자인 키를 대신 바꿔주지 않는다.
 */
public record ArchiveUpdateRequest(
        @Size(min = 1, max = 60) String title,
        ArchiveTheme theme,
        @Pattern(regexp = "^(cover|polaroid|tape)_[a-z]{2,30}$") String designKey) {

    public boolean isEmpty() {
        return title == null && theme == null && designKey == null;
    }
}
