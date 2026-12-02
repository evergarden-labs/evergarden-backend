package com.evergarden.evergardenbackend.archive.dto;

import com.evergarden.evergardenbackend.archive.entity.ArchiveLayout;

/** 명세의 {@code ArchiveDecoration} 스키마(ARCH-19·20). */
public record ArchiveDecorationResponse(
        Long decorationId,
        String stickerKey,
        ArchiveLayout layout,
        short zOrder,
        Long createdByUserId) {
}
