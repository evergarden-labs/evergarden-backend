package com.evergarden.evergardenbackend.archive.dto;

import com.evergarden.evergardenbackend.archive.entity.ArchiveLayout;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** {@code POST /archives/{archiveId}/decorations}(ARCH-19)의 요청 본문. */
public record ArchiveDecorationCreateRequest(
        @NotBlank @Pattern(regexp = "^(st|flag)_[a-z]{2,30}$") String stickerKey,
        @NotNull ArchiveLayout layout) {
}
