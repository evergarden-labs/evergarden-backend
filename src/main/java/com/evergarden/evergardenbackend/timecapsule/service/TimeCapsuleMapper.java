package com.evergarden.evergardenbackend.timecapsule.service;

import com.evergarden.evergardenbackend.community.dto.Author;
import com.evergarden.evergardenbackend.media.service.MediaMapper;
import com.evergarden.evergardenbackend.user.entity.User;
import lombok.RequiredArgsConstructor;
import com.evergarden.evergardenbackend.media.dto.MediaResponse;
import com.evergarden.evergardenbackend.timecapsule.dto.TimeCapsuleDetail;
import com.evergarden.evergardenbackend.timecapsule.dto.TimeCapsuleSummary;
import com.evergarden.evergardenbackend.timecapsule.dto.UnlockCondition;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsule;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * {@link TimeCapsule} 응답 변환. 목록은 {@link TimeCapsuleSummary}, 상세는 {@link TimeCapsuleDetail}.
 *
 * <p>다른 사람에게 보낸 캡슐이면 보낸 사람·받는 사람을 둘 다 담는다 — 보는 쪽이 누구든 상대는
 * 이미 아는 사람이라 가릴 게 없다. 나에게 쓴 캡슐이면 둘 다 null.
 */
@Component
@RequiredArgsConstructor
public class TimeCapsuleMapper {

    private final MediaMapper mediaMapper;

    /**
     * @param thumbnailUrl 미리 계산해서 넘긴다. {@code OPENED}가 아닐 때 호출자가 실수로
     *                     값을 넘겨도 여기서 다시 한번 가린다 — {@code content}·{@code media}와
     *                     같은 기준(상태가 새는 걸 막는 마지막 방어선)
     */
    public TimeCapsuleSummary toSummary(TimeCapsule capsule, String thumbnailUrl) {
        return new TimeCapsuleSummary(
                capsule.getId(), capsule.getTitle(), capsule.getStatus(), capsule.getUnlockType(),
                capsule.isOpened() ? thumbnailUrl : null, capsule.getCreatedAt(), capsule.getOpenedAt(),
                capsule.getUnlockDate(), capsule.getPlaceName(),
                senderOf(capsule), recipientOf(capsule));
    }

    /**
     * @param thumbnailUrl 미리 계산해서 넘긴다. {@code OPENED}가 아니면 여기서 다시 한번 가린다
     * @param media        미리 계산해서 넘긴다. {@code OPENED}가 아니면 여기서 다시 한번 가린다
     */
    public TimeCapsuleDetail toDetail(TimeCapsule capsule, String thumbnailUrl, List<MediaResponse> media) {
        boolean opened = capsule.isOpened();
        return new TimeCapsuleDetail(
                capsule.getId(), capsule.getTitle(), capsule.getStatus(), capsule.getUnlockType(),
                opened ? thumbnailUrl : null, capsule.getCreatedAt(), capsule.getOpenedAt(),
                capsule.getUnlockDate(), capsule.getPlaceName(),
                unlockCondition(capsule),
                opened ? capsule.getContent() : null,
                opened ? media : List.of(),
                senderOf(capsule), recipientOf(capsule));
    }

    private Author senderOf(TimeCapsule capsule) {
        return capsule.isToSelf() ? null : authorOf(capsule.getSender());
    }

    private Author recipientOf(TimeCapsule capsule) {
        return capsule.isToSelf() ? null : authorOf(capsule.getOwner());
    }

    private Author authorOf(User user) {
        return Author.of(user, mediaMapper.presignProfileUrl(user.getProfileMedia()));
    }

    private UnlockCondition unlockCondition(TimeCapsule capsule) {
        boolean satisfied = capsule.getStatus() != TimeCapsuleStatus.SEALED;
        Double lat = capsule.getUnlockLat() != null ? capsule.getUnlockLat().doubleValue() : null;
        Double lng = capsule.getUnlockLng() != null ? capsule.getUnlockLng().doubleValue() : null;
        return new UnlockCondition(capsule.getUnlockType(), satisfied,
                capsule.getUnlockDate(), lat, lng, capsule.getUnlockRadiusM(), capsule.getPlaceName());
    }
}
