package com.evergarden.evergardenbackend.archive.dto;

import com.evergarden.evergardenbackend.archive.entity.ArchiveLayout;

/** {@code PATCH /archives/{archiveId}/decorations/{decorationId}}(ARCH-20)의 요청 본문. 보내지 않은 필드는 안 바뀐다. */
public record ArchiveDecorationUpdateRequest(ArchiveLayout layout, Short zOrder) {

    public boolean isEmpty() {
        return layout == null && zOrder == null;
    }
}
