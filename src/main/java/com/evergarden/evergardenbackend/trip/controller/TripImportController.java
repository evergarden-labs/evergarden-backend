package com.evergarden.evergardenbackend.trip.controller;

import com.evergarden.evergardenbackend.global.response.ApiResponse;
import com.evergarden.evergardenbackend.global.security.AuthPrincipal;
import com.evergarden.evergardenbackend.trip.dto.ImportCourseRequest;
import com.evergarden.evergardenbackend.trip.dto.TripDetail;
import com.evergarden.evergardenbackend.trip.service.TripImportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** COMM-03 · PLAN-12. 명세: {@code evergardenapi.yaml}의 {@code /posts/{postId}/course} · {@code /course/import}. */
@RestController
@RequestMapping("/posts/{postId}/course")
@RequiredArgsConstructor
public class TripImportController {

    private final TripImportService tripImportService;

    /** COMM-03. 공유된 코스 미리보기 — 장소 · 순서 · 메모까지 읽기 전용. */
    @GetMapping
    public ApiResponse<TripDetail> preview(@PathVariable Long postId) {
        return ApiResponse.of(tripImportService.previewCourse(postId));
    }

    @PostMapping("/import")
    public ApiResponse<TripDetail> importCourse(
            @AuthenticationPrincipal AuthPrincipal me,
            @PathVariable Long postId,
            @Valid @RequestBody ImportCourseRequest request) {
        return ApiResponse.of(tripImportService.importCourse(me.userId(), postId, request));
    }
}
