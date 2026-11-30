package com.evergarden.evergardenbackend.archive.dto;

import com.evergarden.evergardenbackend.archive.entity.ArchiveCollaborator;
import com.evergarden.evergardenbackend.archive.entity.CollaboratorRole;
import com.evergarden.evergardenbackend.archive.entity.CollaboratorStatus;
import java.time.LocalDateTime;

/**
 * 명세의 {@code Collaborator} 스키마.
 *
 * <p>{@code profileImageUrl}은 호출하는 쪽이 {@code MediaMapper.presignProfileUrl()}로
 * 미리 구한 값을 넘겨야 한다(ADR-068) — {@code User.profileMedia}가 URL이 아니라
 * Media 참조라서, 이 레코드만으로는 presign을 할 수 없다.
 */
public record CollaboratorResponse(
        Long userId,
        String nickname,
        String profileImageUrl,
        CollaboratorRole role,
        CollaboratorStatus status,
        LocalDateTime invitedAt,
        LocalDateTime joinedAt) {

    public static CollaboratorResponse of(ArchiveCollaborator collaborator, String profileImageUrl) {
        return new CollaboratorResponse(
                collaborator.getUser().getId(),
                collaborator.getUser().getNickname(),
                profileImageUrl,
                collaborator.getRole(),
                collaborator.getStatus(),
                collaborator.getInvitedAt(),
                collaborator.getJoinedAt());
    }
}
