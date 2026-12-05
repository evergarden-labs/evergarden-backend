package com.evergarden.evergardenbackend.timecapsule.dto;

import com.evergarden.evergardenbackend.community.dto.Author;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus;
import com.evergarden.evergardenbackend.timecapsule.entity.UnlockType;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 명세의 {@code TimeCapsuleSummary} 스키마. 목록용이라 내용을 담지 않는다.
 * 열리는 조건 중 날짜·장소 이름은 담는다 — 목록에서 "2030.01.01 · D-1130", "해운대해수욕장 근처에서"처럼
 * 언제·어디서 열리는지 보여 주려고. 사용자가 직접 정한 조건이라 봉인 중이어도 새는 내용이 아니다.
 * 좌표·반경은 상세({@code unlockCondition})에만 둔다.
 */
public record TimeCapsuleSummary(
        Long capsuleId,
        String title,
        TimeCapsuleStatus status,
        UnlockType unlockType,
        String thumbnailUrl,
        LocalDateTime createdAt,
        LocalDateTime openedAt,
        /** {@code DATE}일 때만. 그 밖엔 null */
        LocalDate unlockDate,
        /** {@code LOCATION}일 때만(이름을 안 정했으면 null). 그 밖엔 null */
        String placeName,
        /** 보낸 사람. 나에게 쓴 캡슐이면 null */
        Author sender,
        /** 받는 사람. 나에게 쓴 캡슐이면 null */
        Author recipient) {
}
