package com.evergarden.evergardenbackend.archive.controller;

import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationCreateRequest;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationResponse;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationUpdateRequest;
import com.evergarden.evergardenbackend.archive.service.ArchiveDecorationService;
import com.evergarden.evergardenbackend.global.response.ApiResponse;
import com.evergarden.evergardenbackend.global.security.AuthPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** ARCH-19·20. 명세: {@code evergardenapi.yaml}의 {@code /archives/{archiveId}/decorations} 계열. */
@RestController
@RequestMapping("/archives/{archiveId}/decorations")
@RequiredArgsConstructor
public class ArchiveDecorationController {

    private final ArchiveDecorationService archiveDecorationService;

    @PostMapping
    public ApiResponse<ArchiveDecorationResponse> add(
            @AuthenticationPrincipal AuthPrincipal me,
            @PathVariable Long archiveId,
            @Valid @RequestBody ArchiveDecorationCreateRequest request) {
        return ApiResponse.of(archiveDecorationService.add(me.userId(), archiveId, request));
    }

    @PatchMapping("/{decorationId}")
    public ApiResponse<ArchiveDecorationResponse> update(
            @AuthenticationPrincipal AuthPrincipal me,
            @PathVariable Long archiveId,
            @PathVariable Long decorationId,
            @Valid @RequestBody ArchiveDecorationUpdateRequest request) {
        return ApiResponse.of(archiveDecorationService.update(me.userId(), archiveId, decorationId, request));
    }

    @DeleteMapping("/{decorationId}")
    public ApiResponse<Void> remove(
            @AuthenticationPrincipal AuthPrincipal me,
            @PathVariable Long archiveId,
            @PathVariable Long decorationId) {
        archiveDecorationService.remove(me.userId(), archiveId, decorationId);
        return ApiResponse.empty();
    }
}
