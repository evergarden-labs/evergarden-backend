package com.evergarden.evergardenbackend.archive.service;

import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationCreateRequest;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationResponse;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationUpdateRequest;
import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveDecoration;
import com.evergarden.evergardenbackend.archive.entity.ArchiveLayout;
import com.evergarden.evergardenbackend.archive.event.ArchiveRealtimeEvent;
import com.evergarden.evergardenbackend.archive.repository.ArchiveDecorationRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 아카이브 꾸미기 스티커·깃발 관리(ARCH-19·20, ADR-072).
 *
 * <p>권한은 사진 편집과 같다 — {@link ArchiveAccessGuard#checkEditable}을 그대로 쓴다.
 * 테마·디자인이 바뀌어도 스티커는 그대로 둔다 — 서버가 옮기거나 지우지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ArchiveDecorationService {

    /** 한 아카이브에 붙일 수 있는 스티커 수 상한. 넘으면 INVALID_REQUEST. */
    private static final int MAX_DECORATIONS_PER_ARCHIVE = 100;

    private final ArchiveRepository archiveRepository;
    private final ArchiveDecorationRepository decorationRepository;
    private final UserRepository userRepository;
    private final ArchiveAccessGuard accessGuard;
    private final ArchiveMapper archiveMapper;
    private final ApplicationEventPublisher eventPublisher;

    public ArchiveDecorationResponse add(Long userId, Long archiveId, ArchiveDecorationCreateRequest request) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);
        validateLayout(request.layout());

        long currentCount = decorationRepository.countByArchive(archive);
        if (currentCount >= MAX_DECORATIONS_PER_ARCHIVE) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }

        User creator = userRepository.getReferenceById(userId);
        short nextZOrder = (short) (currentCount + 1);
        ArchiveDecoration decoration = ArchiveDecoration.builder()
                .archive(archive)
                .stickerKey(request.stickerKey())
                .layout(request.layout())
                .zOrder(nextZOrder)
                .createdBy(creator)
                .build();
        decorationRepository.save(decoration);

        ArchiveDecorationResponse response = archiveMapper.toDecorationResponse(decoration);
        eventPublisher.publishEvent(new ArchiveRealtimeEvent(archiveId, userId, "decoration.added", response));
        return response;
    }

    public ArchiveDecorationResponse update(Long userId, Long archiveId, Long decorationId,
                                             ArchiveDecorationUpdateRequest request) {
        if (request.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);
        ArchiveDecoration decoration = findDecoration(archive, decorationId);
        validateLayout(request.layout());

        decoration.update(request.layout(), request.zOrder());
        ArchiveDecorationResponse response = archiveMapper.toDecorationResponse(decoration);
        eventPublisher.publishEvent(new ArchiveRealtimeEvent(archiveId, userId, "decoration.updated", response));
        return response;
    }

    public void remove(Long userId, Long archiveId, Long decorationId) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);
        ArchiveDecoration decoration = findDecoration(archive, decorationId);

        decorationRepository.delete(decoration);
        eventPublisher.publishEvent(new ArchiveRealtimeEvent(
                archiveId, userId, "decoration.removed", Map.of("decorationId", decorationId)));
    }

    /** {@code ArchiveLayout.page}의 최댓값(ADR-076) — {@code ArchiveItemService}와 같은 값. */
    private static final int MAX_PAGE = 99;

    /**
     * x/y/width/height는 0~1, rotation은 −180~180, page는 0~{@value #MAX_PAGE}(ADR-072·076)
     * — {@code ArchiveItemService.validateLayout}과 같은 방식.
     */
    private void validateLayout(ArchiveLayout layout) {
        if (layout == null) {
            return;
        }
        if (outOfUnitRange(layout.x()) || outOfUnitRange(layout.y())
                || outOfUnitRange(layout.width()) || outOfUnitRange(layout.height())
                || layout.rotation() < -180 || layout.rotation() > 180
                || layout.page() < 0 || layout.page() > MAX_PAGE) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    private boolean outOfUnitRange(double value) {
        return value < 0 || value > 1;
    }

    private ArchiveDecoration findDecoration(Archive archive, Long decorationId) {
        ArchiveDecoration decoration = decorationRepository.findById(decorationId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ARCHIVE_DECORATION_NOT_FOUND));
        if (!decoration.getArchive().getId().equals(archive.getId())) {
            throw new BusinessException(ErrorCode.ARCHIVE_DECORATION_NOT_FOUND);
        }
        return decoration;
    }

    private Archive findArchive(Long archiveId) {
        return archiveRepository.findById(archiveId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ARCHIVE_NOT_FOUND));
    }
}
