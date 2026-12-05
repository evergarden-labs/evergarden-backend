package com.evergarden.evergardenbackend.timecapsule.repository;

import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsule;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus;
import com.evergarden.evergardenbackend.timecapsule.entity.UnlockType;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TimeCapsuleRepository extends JpaRepository<TimeCapsule, Long> {

    /*
     * 받는 사람 목록에 걸리는 조회는 모두 받는 사람이 지운 캡슐(recipientDeletedAt)을 뺀다 —
     * 받는 사람에겐 없는 캡슐이라 목록 · 개수 · 해제 판정 · 알림 어디에도 나오면 안 된다
     * (docs/capsule-recipient-review.md "지운 캡슐 빼야 하는 곳").
     */

    /** 위치 해제 판정(TC-04) 대상 — 아직 안 열렸고 위치 조건인 것만. 개인 규모라 페이지 없이 전부 본다. */
    List<TimeCapsule> findByOwner_IdAndUnlockTypeAndStatusAndRecipientDeletedAtIsNull(Long ownerId, UnlockType unlockType, TimeCapsuleStatus status);

    /** 상태별 캡슐 수. 마이페이지의 {@code sealedCapsuleCount}/{@code unlockableCapsuleCount}(MY-01). */
    long countByOwner_IdAndStatusAndRecipientDeletedAtIsNull(Long ownerId, TimeCapsuleStatus status);

    /**
     * 날짜 해제 배치 대상 — 전체 사용자를 통틀어, 날짜 조건이고 아직 안 열렸고
     * {@code unlockDate}가 오늘이거나 지난 것. 매일 한 번 도는 배치라 개수가 많지
     * 않을 것으로 보고 페이지 없이 전부 가져온다.
     */
    List<TimeCapsule> findByUnlockTypeAndStatusAndUnlockDateLessThanEqualAndRecipientDeletedAtIsNull(
            UnlockType unlockType, TimeCapsuleStatus status, LocalDate date);

    /** 봉인·해제 함께, 최신순(TC-02). 커서는 id 내림차순(ADR-011·ADR-058). */
    @Query("""
            SELECT c FROM TimeCapsule c
            WHERE c.owner.id = :userId
              AND c.recipientDeletedAt IS NULL
              AND (:cursorId IS NULL OR c.id < :cursorId)
            ORDER BY c.id DESC
            """)
    List<TimeCapsule> findAllByOwner(@Param("userId") Long userId, @Param("cursorId") Long cursorId, Pageable pageable);

    /**
     * 열어본 것만 최근에 연 순서로(TC-06) — 첫 페이지.
     * 다음 페이지는 {@link #findOpenedByOwnerAfter}. 한 쿼리에 {@code :cursorOpenedAt IS NULL}로
     * 합쳐 두면 첫 페이지에서 null 시각을 PostgreSQL이 타입을 못 정해
     * ("could not determine data type of parameter") 실패해서 둘로 나눴다.
     */
    @Query("""
            SELECT c FROM TimeCapsule c
            WHERE c.owner.id = :userId
              AND c.recipientDeletedAt IS NULL
              AND c.status = com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.OPENED
            ORDER BY c.openedAt DESC, c.id DESC
            """)
    List<TimeCapsule> findOpenedByOwner(@Param("userId") Long userId, Pageable pageable);

    /**
     * 열어본 것 — 커서 다음 페이지. {@code openedAt}만으로 커서를 만들면 두 캡슐이
     * 같은 순간(같은 요청 안 등)에 열려도 정렬이 흔들릴 수 있어 {@code id}를 동률 기준으로
     * 같이 둔다 — 인기 피드 커서와 같은 이유의 키셋 페이지네이션이다.
     */
    @Query("""
            SELECT c FROM TimeCapsule c
            WHERE c.owner.id = :userId
              AND c.recipientDeletedAt IS NULL
              AND c.status = com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.OPENED
              AND (c.openedAt < :cursorOpenedAt
                    OR (c.openedAt = :cursorOpenedAt AND c.id < :cursorId))
            ORDER BY c.openedAt DESC, c.id DESC
            """)
    List<TimeCapsule> findOpenedByOwnerAfter(@Param("userId") Long userId,
                                             @Param("cursorOpenedAt") LocalDateTime cursorOpenedAt,
                                             @Param("cursorId") Long cursorId, Pageable pageable);

    /**
     * 내가 다른 사람에게 보낸 캡슐, 최신순. 나에게 쓴 캡슐(보낸 사람 = 받는 사람)은 받은 목록에
     * 이미 있으니 빼고, 내가 보낸 목록에서 지운 것도 뺀다. 받는 사람이 지운 건 그대로 둔다 —
     * 보낸 사람 쪽 목록은 보낸 사람만 지운다. 인덱스는 {@code time_capsules_sender_idx (sender_id, id DESC)}.
     */
    @Query("""
            SELECT c FROM TimeCapsule c
            WHERE c.sender.id = :userId
              AND c.owner.id <> :userId
              AND c.senderDeletedAt IS NULL
              AND (:cursorId IS NULL OR c.id < :cursorId)
            ORDER BY c.id DESC
            """)
    List<TimeCapsule> findAllSentBy(@Param("userId") Long userId, @Param("cursorId") Long cursorId, Pageable pageable);
}
