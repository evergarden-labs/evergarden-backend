package com.evergarden.evergardenbackend.archive.service;

import com.evergarden.evergardenbackend.archive.dto.ArchiveDetail;
import com.evergarden.evergardenbackend.archive.dto.CollaborationSession;
import com.evergarden.evergardenbackend.archive.dto.CollaboratorResponse;
import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveCollaborator;
import com.evergarden.evergardenbackend.archive.entity.ArchiveDecoration;
import com.evergarden.evergardenbackend.archive.entity.ArchiveItem;
import com.evergarden.evergardenbackend.archive.entity.CollaboratorStatus;
import com.evergarden.evergardenbackend.archive.event.ArchiveRealtimeEvent;
import com.evergarden.evergardenbackend.archive.repository.ArchiveCollaboratorRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveDecorationRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveItemRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.archive.websocket.ArchiveEditorRegistry;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.media.service.MediaMapper;
import com.evergarden.evergardenbackend.notification.entity.NotificationTargetType;
import com.evergarden.evergardenbackend.notification.entity.NotificationType;
import com.evergarden.evergardenbackend.notification.service.NotificationService;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 아카이브 공동 편집 초대·수락·거절·나가기·종료(ARCH-10·11·13·14·18).
 *
 * <p>초대 알림(NOTI-02)은 {@code TimeCapsuleService.notifyUnlockable()}과 같은 방식으로
 * {@code NotificationService.notify()}를 직접 호출한다 — 이 도메인엔 아직 이벤트
 * 발행/구독으로 여러 소비자가 갈라지는 경우가 없어서, {@code ArchiveRealtimeEvent}처럼
 * 별도 이벤트로 분리할 이유가 없다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class ArchiveCollaborationService {

    private final ArchiveRepository archiveRepository;
    private final ArchiveItemRepository archiveItemRepository;
    private final ArchiveCollaboratorRepository collaboratorRepository;
    private final ArchiveDecorationRepository decorationRepository;
    private final UserRepository userRepository;
    private final ArchiveAccessGuard accessGuard;
    private final ArchiveMapper archiveMapper;
    private final ArchiveEditorRegistry editorRegistry;
    private final ApplicationEventPublisher eventPublisher;
    private final NotificationService notificationService;
    private final MediaMapper mediaMapper;

    @Value("${websocket.public-url}")
    private String websocketUrl;

    /** 실시간 편집 접속 정보를 발급한다(ARCH-12). 편집 권한이 있어야 하고, 종료됐으면 못 받는다. */
    public CollaborationSession getSession(Long userId, Long archiveId) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkEditable(archive, userId);

        Set<Long> activeUserIds = Set.copyOf(editorRegistry.activeUserIds(archiveId));
        List<CollaboratorResponse> activeEditors = collaboratorRepository.findByArchive(archive).stream()
                .filter(c -> activeUserIds.contains(c.getUser().getId()))
                .map(this::toResponse)
                .toList();

        return new CollaborationSession(websocketUrl, "/topic/archives/" + archiveId, activeEditors);
    }

    /** 소유자만 초대할 수 있다. 처음 초대하면 공동 편집이 열린다(ARCH-10). */
    public CollaboratorResponse invite(Long userId, Long archiveId, Long inviteeId) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkOwnerAndEditable(archive, userId);

        User invitee = userRepository.findById(inviteeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        ArchiveCollaborator collaborator = collaboratorRepository
                .findByArchiveAndUser_Id(archive, inviteeId)
                .map(existing -> reinviteOrReject(existing))
                .orElseGet(() -> collaboratorRepository.save(
                        ArchiveCollaborator.invite(archive, invitee, LocalDateTime.now())));

        archive.openCollaboration();
        notificationService.notify(invitee, NotificationType.COLLAB_INVITE, "공동 편집 초대",
                "\"" + archive.getTitle() + "\" 아카이브에 초대됐어요.", NotificationTargetType.ARCHIVE, archiveId);
        return toResponse(collaborator);
    }

    /** 초대를 수락한다(ARCH-11). */
    public CollaboratorResponse accept(Long userId, Long archiveId) {
        Archive archive = findArchive(archiveId);
        ArchiveCollaborator collaborator = invitedCollaborator(archive, userId);
        if (!archive.isEditable()) {
            throw new BusinessException(ErrorCode.COLLABORATION_CLOSED);
        }
        collaborator.accept(LocalDateTime.now());
        return toResponse(collaborator);
    }

    private CollaboratorResponse toResponse(ArchiveCollaborator collaborator) {
        return CollaboratorResponse.of(
                collaborator, mediaMapper.presignProfileUrl(collaborator.getUser().getProfileMedia()));
    }

    /**
     * 초대를 거절한다(ARCH-18). 초대 자체를 지운다 — 나중에 같은 아카이브에서
     * 다시 초대받을 수 있어야 하는데, {@code (archive_id, user_id)}가 유니크라
     * 행을 남겨두면 재초대 때 값을 재사용해야 하는 번거로움이 생긴다.
     */
    public void decline(Long userId, Long archiveId) {
        Archive archive = findArchive(archiveId);
        ArchiveCollaborator collaborator = invitedCollaborator(archive, userId);
        collaboratorRepository.delete(collaborator);
    }

    /** 참여 중인 아카이브에서 스스로 빠진다(ARCH-13). 소유자는 나갈 수 없다. */
    public void leave(Long userId, Long archiveId) {
        Archive archive = findArchive(archiveId);
        if (archive.isOwnedBy(userId)) {
            throw new BusinessException(ErrorCode.NOT_RESOURCE_OWNER);
        }
        ArchiveCollaborator collaborator = collaboratorRepository.findByArchiveAndUser_Id(archive, userId)
                .filter(ArchiveCollaborator::canEdit)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_COLLABORATOR));
        collaborator.leave();
    }

    /** 공동 편집을 끝낸다(ARCH-14). 소유자만, 이미 종료됐으면 다시 못 끝낸다. */
    public ArchiveDetail close(Long userId, Long archiveId) {
        Archive archive = findArchive(archiveId);
        accessGuard.checkOwnerAndEditable(archive, userId);
        archive.closeCollaboration();
        eventPublisher.publishEvent(new ArchiveRealtimeEvent(archiveId, userId, "collaboration.closed", null));
        return toDetail(archive, userId);
    }

    /** 기존 행이 있으면 상태에 따라 재초대하거나 중복 오류를 던진다. */
    private ArchiveCollaborator reinviteOrReject(ArchiveCollaborator existing) {
        return switch (existing.getStatus()) {
            case INVITED -> throw new BusinessException(ErrorCode.ALREADY_INVITED);
            case JOINED -> throw new BusinessException(ErrorCode.ALREADY_COLLABORATOR);
            case LEFT -> {
                existing.reinvite(LocalDateTime.now());
                yield existing;
            }
        };
    }

    /** 초대받은 적 있는지 확인한다. LEFT는 더 이상 "지금 초대받은 상태"가 아니다. */
    private ArchiveCollaborator invitedCollaborator(Archive archive, Long userId) {
        ArchiveCollaborator collaborator = collaboratorRepository.findByArchiveAndUser_Id(archive, userId)
                .filter(c -> c.getStatus() != CollaboratorStatus.LEFT)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_COLLABORATOR));
        if (collaborator.getStatus() == CollaboratorStatus.JOINED) {
            throw new BusinessException(ErrorCode.ALREADY_COLLABORATOR);
        }
        return collaborator;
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
