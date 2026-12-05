package com.evergarden.evergardenbackend.archive.service;

import com.evergarden.evergardenbackend.archive.dto.ArchiveDetail;
import com.evergarden.evergardenbackend.archive.dto.SharedArchivePreview;
import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveCollaborator;
import com.evergarden.evergardenbackend.archive.entity.ArchiveDecoration;
import com.evergarden.evergardenbackend.archive.entity.ArchiveItem;
import com.evergarden.evergardenbackend.archive.entity.ArchiveLayoutSlot;
import com.evergarden.evergardenbackend.archive.repository.ArchiveCollaboratorRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveDecorationRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveItemRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.community.entity.Post;
import com.evergarden.evergardenbackend.community.repository.PostRepository;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 아카이브 복제(ARCH-15)와 공유 아카이브 보기(COMM-03) · 가져오기(ARCH-16). */
@Service
@RequiredArgsConstructor
@Transactional
public class ArchiveCopyService {

    private final ArchiveRepository archiveRepository;
    private final ArchiveItemRepository archiveItemRepository;
    private final ArchiveCollaboratorRepository collaboratorRepository;
    private final ArchiveDecorationRepository decorationRepository;
    private final PostRepository postRepository;
    private final UserRepository userRepository;
    private final ArchiveAccessGuard accessGuard;
    private final ArchiveMapper archiveMapper;

    /**
     * 함께 만든 아카이브를 내용까지 통째로 복제한다. 종료된 공동 편집도 복제할 수 있다(ADR-039) —
     * 그래서 {@link ArchiveAccessGuard#checkViewable}만 확인하고 {@code checkEditable}은 안 쓴다.
     */
    public ArchiveDetail duplicate(Long userId, Long archiveId, String requestedTitle) {
        Archive original = findArchive(archiveId);
        accessGuard.checkViewable(original, userId);

        User newOwner = userRepository.getReferenceById(userId);
        String title = (requestedTitle != null && !requestedTitle.isBlank())
                ? requestedTitle : original.getTitle();

        Archive copy = Archive.builder()
                .owner(newOwner)
                .title(title)
                .theme(original.getTheme())
                .designKey(original.getDesignKey())
                .originArchive(original)
                .build();
        archiveRepository.save(copy);
        collaboratorRepository.save(ArchiveCollaborator.owner(copy, newOwner, LocalDateTime.now()));

        copyItems(original, copy);
        copyDecorations(original, copy);
        copy.refreshPeriod(original.getStartDate(), original.getEndDate());

        return toDetail(copy, userId);
    }

    /**
     * 커뮤니티 게시물에 공유된 아카이브의 틀만 가져온다. 사진·영상·지역·캡션은 가져오지 않고
     * 배치·순서만 {@code layoutTemplate}으로 남긴다(ADR-057) — {@link ArchiveItem}은 만들지 않는다.
     */
    public ArchiveDetail importShared(Long userId, Long postId, String title) {
        Archive original = sharedArchiveOf(postId);

        User newOwner = userRepository.getReferenceById(userId);
        Archive copy = Archive.builder()
                .owner(newOwner)
                .title(title)
                .theme(original.getTheme())
                .designKey(original.getDesignKey())
                .originArchive(original)
                .layoutTemplate(layoutTemplateOf(original))
                .build();
        archiveRepository.save(copy);
        collaboratorRepository.save(ArchiveCollaborator.owner(copy, newOwner, LocalDateTime.now()));
        copyDecorations(original, copy);

        return toDetail(copy, userId);
    }

    /** 항목·미디어 참조·대표 사진까지 그대로 복사한다. 미디어 자체는 새로 만들지 않고 같은 것을 가리킨다. */
    private void copyItems(Archive original, Archive copy) {
        List<ArchiveItem> originalItems = archiveItemRepository.findByArchiveOrderBySortOrderAsc(original);
        Map<Long, ArchiveItem> originalIdToCopy = new HashMap<>();
        List<ArchiveItem> copiedItems = new ArrayList<>();
        for (ArchiveItem item : originalItems) {
            ArchiveItem copied = ArchiveItem.builder()
                    .archive(copy)
                    .media(item.getMedia())
                    .sortOrder(item.getSortOrder())
                    .layout(item.getLayout())
                    .caption(item.getCaption())
                    .build();
            copiedItems.add(copied);
            originalIdToCopy.put(item.getId(), copied);
        }
        archiveItemRepository.saveAll(copiedItems);

        if (original.getCoverItem() != null) {
            copy.changeCover(originalIdToCopy.get(original.getCoverItem().getId()));
        }
    }

    /**
     * 스티커를 그대로 복사한다(ADR-072). 미디어 의존이 없는 순수 데이터라 파일 복제
     * 없이 행만 복사하면 된다. ARCH-15·16 둘 다 "틀"로 취급해 복제한다 — 개인 사진이
     * 아니라 꾸밈이기 때문이다. 원래 붙인 사람({@code createdBy})도 그대로 유지한다
     * ({@code copyItems}가 {@code media.uploader}를 바꾸지 않는 것과 같은 원칙).
     */
    private void copyDecorations(Archive original, Archive copy) {
        List<ArchiveDecoration> originalDecorations = decorationRepository.findByArchiveOrderByZOrderAsc(original);
        List<ArchiveDecoration> copiedDecorations = originalDecorations.stream()
                .map(decoration -> ArchiveDecoration.builder()
                        .archive(copy)
                        .stickerKey(decoration.getStickerKey())
                        .layout(decoration.getLayout())
                        .zOrder(decoration.getZOrder())
                        .createdBy(decoration.getCreatedBy())
                        .build())
                .toList();
        decorationRepository.saveAll(copiedDecorations);
    }

    private List<ArchiveLayoutSlot> layoutTemplateOf(Archive original) {
        return archiveItemRepository.findByArchiveOrderBySortOrderAsc(original).stream()
                .map(item -> new ArchiveLayoutSlot(item.getSortOrder(), item.getLayout()))
                .toList();
    }

    /**
     * 게시물에 공유된 아카이브를 남도 볼 수 있게 읽기 전용으로 준다(COMM-03). 참여자가 아니어도
     * 볼 수 있는 건 작성자가 커뮤니티에 공개했기 때문이라, 게시물을 거쳐서만 열린다 —
     * 게시물이 지워지면 함께 닫힌다.
     */
    @Transactional(readOnly = true)
    public SharedArchivePreview previewShared(Long postId) {
        Archive original = sharedArchiveOf(postId);
        List<ArchiveItem> items = archiveItemRepository.findByArchiveOrderBySortOrderAsc(original);
        List<ArchiveDecoration> decorations = decorationRepository.findByArchiveOrderByZOrderAsc(original);
        return archiveMapper.toPreview(original, items, decorations);
    }

    /** 지워진 게시물이면 POST_NOT_FOUND, 아카이브를 공유하지 않았거나 원본이 지워졌으면 ARCHIVE_NOT_FOUND. */
    private Archive sharedArchiveOf(Long postId) {
        Post post = postRepository.findById(postId)
                .filter(p -> !p.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.POST_NOT_FOUND));
        Archive original = post.getSharedArchive();
        if (original == null) {
            throw new BusinessException(ErrorCode.ARCHIVE_NOT_FOUND);
        }
        return original;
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
