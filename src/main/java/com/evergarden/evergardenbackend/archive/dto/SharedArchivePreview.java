package com.evergarden.evergardenbackend.archive.dto;

import com.evergarden.evergardenbackend.archive.entity.ArchiveLayoutSlot;
import com.evergarden.evergardenbackend.archive.entity.ArchiveTheme;
import java.time.LocalDate;
import java.util.List;

/**
 * {@code GET /posts/{postId}/archive}(COMM-03)의 응답 — 게시물에 공유된 아카이브를 남이 보는
 * 읽기 전용 모양이다. {@link ArchiveDetail}에서 보는 사람과 상관있는 값(myRole)과 참여자
 * 목록·공동 편집 상태처럼 작성자 쪽 사정만 담은 값을 뺐다. 작성자가 커뮤니티에 공개한 것이라
 * 사진·영상·캡션과 꾸밈은 그대로 보여 준다.
 */
public record SharedArchivePreview(
        Long archiveId,
        String title,
        ArchiveTheme theme,
        String designKey,
        String coverImageUrl,
        LocalDate startDate,
        LocalDate endDate,
        int itemCount,
        List<ArchiveItemResponse> items,
        List<ArchiveLayoutSlot> layoutTemplate,
        List<ArchiveDecorationResponse> decorations) {
}
