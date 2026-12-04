package com.evergarden.evergardenbackend.archive.service;

import com.evergarden.evergardenbackend.archive.dto.ArchiveCoverRequest;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDetail;
import com.evergarden.evergardenbackend.archive.dto.ArchiveItemResponse;
import com.evergarden.evergardenbackend.archive.dto.ArchiveItemUpdateRequest;
import com.evergarden.evergardenbackend.archive.dto.ArchiveItemsAddRequest;
import com.evergarden.evergardenbackend.archive.dto.ArchiveLayoutRequest;
import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveCollaborator;
import com.evergarden.evergardenbackend.archive.entity.ArchiveDecoration;
import com.evergarden.evergardenbackend.archive.entity.ArchiveItem;
import com.evergarden.evergardenbackend.archive.entity.ArchiveLayout;
import com.evergarden.evergardenbackend.archive.event.ArchiveRealtimeEvent;
import com.evergarden.evergardenbackend.archive.repository.ArchiveCollaboratorRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveDecorationRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveItemRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 아카이브에 배치된 사진·영상 관리(ARCH-06·07·08). */
@Service
@RequiredArgsConstructor
@Transactional
public class ArchiveItemService {

    private final ArchiveRepository archiveRepository;
    private final ArchiveItemRepository archiveItemRepository;
    private final ArchiveCollaboratorRepository collaboratorRepository;
    private final ArchiveDecorationRepository decorationRepository;
    private final MediaRepository mediaRepository;
    private final ArchiveAccessGuard accessGuard;
    private final ArchiveMapper archiveMapper;
    private final ApplicationEventPublisher eventPublisher;

    public List<ArchiveItemResponse> addItems(Long userId, Long archiveId, ArchiveItemsAddRequest request) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);

        List<Long> mediaIds = request.items().stream().map(ArchiveItemsAddRequest.Item::mediaId).toList();
        Map<Long, Media> mediaById = mediaRepository.findAllById(mediaIds).stream()
                .collect(Collectors.toMap(Media::getId, m -> m));
        for (Long mediaId : mediaIds) {
            Media media = mediaById.get(mediaId);
            // PENDING(업로드 미완료)인 것도 못 찾은 것과 같게 본다 — 아직 못 쓰는 상태이기는 마찬가지다
            if (media == null || !media.isReady()) {
                throw new BusinessException(ErrorCode.MEDIA_NOT_FOUND);
            }
            if (!media.isUploadedBy(userId)) {
                throw new BusinessException(ErrorCode.NOT_RESOURCE_OWNER);
            }
        }
        request.items().forEach(item -> validateLayout(item.layout()));

        short nextOrder = (short) (archiveItemRepository.countByArchive(archive) + 1);
        int startPage = nextDefaultPage(archive);
        List<ArchiveItem> created = new ArrayList<>();
        List<ArchiveItemsAddRequest.Item> items = request.items();
        for (int i = 0; i < items.size(); i++) {
            ArchiveItemsAddRequest.Item item = items.get(i);
            ArchiveLayout layout = item.layout() != null ? item.layout() : defaultLayout(i, startPage);
            created.add(ArchiveItem.builder()
                    .archive(archive)
                    .media(mediaById.get(item.mediaId()))
                    .sortOrder((short) (nextOrder + i))
                    .layout(layout)
                    .caption(item.caption())
                    .build());
        }
        archiveItemRepository.saveAll(created);
        refreshPeriod(archive);

        List<ArchiveItemResponse> responses = created.stream()
                .map(item -> archiveMapper.toItemResponse(archive, item)).toList();
        eventPublisher.publishEvent(new ArchiveRealtimeEvent(archiveId, userId, "item.added", responses));
        return responses;
    }

    public ArchiveItemResponse updateItem(Long userId, Long archiveId, Long itemId,
                                          ArchiveItemUpdateRequest request) {
        if (request.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);
        ArchiveItem item = findItem(archive, itemId);
        validateLayout(request.layout());

        item.update(request.sortOrder(), request.layout(), request.caption());
        ArchiveItemResponse response = archiveMapper.toItemResponse(archive, item);
        eventPublisher.publishEvent(new ArchiveRealtimeEvent(archiveId, userId, "item.updated", response));
        return response;
    }

    public void removeItem(Long userId, Long archiveId, Long itemId) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);
        ArchiveItem item = findItem(archive, itemId);

        if (archive.getCoverItem() != null && archive.getCoverItem().getId().equals(itemId)) {
            archive.changeCover(null);
        }
        archiveItemRepository.delete(item);
        renumberRemaining(archive);
        refreshPeriod(archive);
        eventPublisher.publishEvent(
                new ArchiveRealtimeEvent(archiveId, userId, "item.removed", Map.of("itemId", itemId)));
    }

    /** 전체 항목을 통째로 다시 배치한다(ARCH-07). 부분 전송은 거부한다. */
    public ArchiveDetail replaceLayout(Long userId, Long archiveId, ArchiveLayoutRequest request) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);

        List<ArchiveItem> current = archiveItemRepository.findByArchiveOrderBySortOrderAsc(archive);
        if (current.size() != request.items().size()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        Map<Long, ArchiveItem> byId = current.stream()
                .collect(Collectors.toMap(ArchiveItem::getId, i -> i));

        for (ArchiveLayoutRequest.Item req : request.items()) {
            if (!byId.containsKey(req.itemId())) {
                throw new BusinessException(ErrorCode.ARCHIVE_ITEM_NOT_FOUND);
            }
            validateLayout(req.layout());
        }
        for (ArchiveLayoutRequest.Item req : request.items()) {
            byId.get(req.itemId()).reorder(req.sortOrder(), req.layout());
        }

        ArchiveDetail detail = toDetail(archive, userId);
        eventPublisher.publishEvent(
                new ArchiveRealtimeEvent(archiveId, userId, "layout.replaced", detail.items()));
        return detail;
    }

    public ArchiveDetail setCover(Long userId, Long archiveId, ArchiveCoverRequest request) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);
        ArchiveItem item = findItem(archive, request.itemId());

        if (item.getMedia().getType() != MediaType.IMAGE) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        archive.changeCover(item);
        eventPublisher.publishEvent(
                new ArchiveRealtimeEvent(archiveId, userId, "cover.changed", Map.of("itemId", request.itemId())));
        return toDetail(archive, userId);
    }

    /** 한 쪽에 기본 배치로 채우는 장수(ADR-076) — 그 이상은 다음 쪽으로 넘긴다. */
    private static final int DEFAULT_ITEMS_PER_PAGE = 3;

    /** {@code ArchiveLayout.page}의 최댓값(ADR-076). */
    private static final int MAX_PAGE = 99;

    /**
     * 사진 없이 담을 때 서버가 채우는 기본 배치(ADR-076). {@code startPage}부터 한 쪽에
     * {@value #DEFAULT_ITEMS_PER_PAGE}장씩 채우고 다음 쪽으로 넘긴다 — 세로 위치만 겹치지
     * 않게 늘어놓을 뿐 정교할 필요는 없다. 어차피 앱이 다시 배치하는 것을 전제로 한 값이다.
     */
    private ArchiveLayout defaultLayout(int index, int startPage) {
        int positionInPage = index % DEFAULT_ITEMS_PER_PAGE;
        int page = startPage + index / DEFAULT_ITEMS_PER_PAGE;
        double height = 0.3;
        double y = positionInPage * (height + 0.05);
        return new ArchiveLayout(0.1, y, 0.8, height, 0, page);
    }

    /** 새로 담을 사진이 기본 배치로 시작할 쪽 — 이미 꾸민 쪽에 겹치지 않게 지금 마지막 쪽 다음부터(ADR-076). */
    private int nextDefaultPage(Archive archive) {
        return archiveItemRepository.findByArchiveOrderBySortOrderAsc(archive).stream()
                .mapToInt(item -> item.getLayout().page())
                .max()
                .orElse(-1) + 1;
    }

    private void validateLayout(ArchiveLayout layout) {
        if (layout == null) {
            return;
        }
        if (outOfRange(layout.x()) || outOfRange(layout.y())
                || outOfRange(layout.width()) || outOfRange(layout.height())
                || outOfPageRange(layout.page())) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
    }

    private boolean outOfRange(double value) {
        return value < 0 || value > 1;
    }

    private boolean outOfPageRange(int page) {
        return page < 0 || page > MAX_PAGE;
    }

    private void renumberRemaining(Archive archive) {
        List<ArchiveItem> remaining = archiveItemRepository.findByArchiveOrderBySortOrderAsc(archive);
        short order = 1;
        for (ArchiveItem item : remaining) {
            item.reorder(order++, item.getLayout());
        }
    }

    /** 담긴 사진의 촬영일 범위로 여행 기간을 다시 계산한다(ADR-030). */
    private void refreshPeriod(Archive archive) {
        List<ArchiveItem> items = archiveItemRepository.findByArchiveOrderBySortOrderAsc(archive);
        List<LocalDate> takenDates = items.stream()
                .map(item -> item.getMedia().getTakenAt())
                .filter(Objects::nonNull)
                .map(LocalDateTime::toLocalDate)
                .toList();
        LocalDate start = takenDates.stream().min(Comparator.naturalOrder()).orElse(null);
        LocalDate end = takenDates.stream().max(Comparator.naturalOrder()).orElse(null);
        archive.refreshPeriod(start, end);
    }

    private ArchiveItem findItem(Archive archive, Long itemId) {
        ArchiveItem item = archiveItemRepository.findById(itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ARCHIVE_ITEM_NOT_FOUND));
        if (!item.getArchive().getId().equals(archive.getId())) {
            throw new BusinessException(ErrorCode.ARCHIVE_ITEM_NOT_FOUND);
        }
        return item;
    }

    private Archive findArchive(Long archiveId) {
        return archiveRepository.findById(archiveId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ARCHIVE_NOT_FOUND));
    }

    private ArchiveDetail toDetail(Archive archive, Long userId) {
        List<ArchiveItem> items = archiveItemRepository.findByArchiveOrderBySortOrderAsc(archive);
        List<ArchiveCollaborator> collaborators = collaboratorRepository.findByArchive(archive);
        List<ArchiveDecoration> decorations = decorationRepository.findByArchiveOrderByZOrderAsc(archive);
        return archiveMapper.toDetail(archive, items, collaborators, decorations, userId);
    }
}
