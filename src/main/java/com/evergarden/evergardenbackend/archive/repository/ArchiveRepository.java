package com.evergarden.evergardenbackend.archive.repository;

import com.evergarden.evergardenbackend.archive.entity.Archive;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ArchiveRepository extends JpaRepository<Archive, Long> {

    boolean existsByTrip_Id(Long tripId);

    /** 내가 만든(소유한) 아카이브 수. 마이페이지의 {@code archiveCount}(MY-01) — 참여 중인 것은 안 센다. */
    long countByOwner_Id(Long userId);

    /** 일정에 연결된 아카이브(있으면). 플래너의 {@code linkedArchiveId}용(ADR-001). */
    Optional<Archive> findByTrip_Id(Long tripId);

    /** 내가 만들었거나 참여(JOINED) 중인 아카이브. 커서는 id 기준(ADR-058). */
    @Query("""
            SELECT a FROM Archive a
            WHERE (a.owner.id = :userId OR a.id IN (
                    SELECT ac.archive.id FROM ArchiveCollaborator ac
                    WHERE ac.user.id = :userId
                      AND ac.status = com.evergarden.evergardenbackend.archive.entity.CollaboratorStatus.JOINED))
              AND (:cursorId IS NULL OR a.id < :cursorId)
            ORDER BY a.id DESC
            """)
    List<Archive> findAccessible(@Param("userId") Long userId, @Param("cursorId") Long cursorId, Pageable pageable);

    /**
     * 이름 부분 일치 또는 기간 겹침으로 찾는다(ARCH-04). 기간이 없는 아카이브는
     * 기간 검색에 잡히지 않는다(ADR-030).
     *
     * <p>{@code keyword}·{@code from}·{@code to} 모두 {@code CAST}가 꼭 필요하다
     * ({@code PlaceRepository.search()}에서 실제로 겪은 것과 같은 이유) — 둘 다 "오직
     * {@code IS NULL}로만 쓰이는 자리"가 있어서다. {@code keyword}는
     * {@code LOWER(bytea) 함수가 없다}는 500으로, {@code from}·{@code to}는
     * {@code could not determine data type of parameter}로 증상만 다르게 나타난다 —
     * 어느 쪽이든 Hibernate가 그 자리에서 타입 정보 없이 {@code null}만 바인딩해서다.
     */
    @Query("""
            SELECT a FROM Archive a
            WHERE (a.owner.id = :userId OR a.id IN (
                    SELECT ac.archive.id FROM ArchiveCollaborator ac
                    WHERE ac.user.id = :userId
                      AND ac.status = com.evergarden.evergardenbackend.archive.entity.CollaboratorStatus.JOINED))
              AND (:cursorId IS NULL OR a.id < :cursorId)
              AND (:keyword IS NULL OR LOWER(a.title) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')))
              AND ((CAST(:from AS date) IS NULL AND CAST(:to AS date) IS NULL) OR (
                    a.startDate IS NOT NULL AND a.endDate IS NOT NULL
                    AND (CAST(:from AS date) IS NULL OR a.endDate >= :from)
                    AND (CAST(:to AS date) IS NULL OR a.startDate <= :to)))
            ORDER BY a.id DESC
            """)
    List<Archive> search(@Param("userId") Long userId, @Param("cursorId") Long cursorId,
                          @Param("keyword") String keyword, @Param("from") LocalDate from,
                          @Param("to") LocalDate to, Pageable pageable);
}
