package com.evergarden.evergardenbackend.archive.repository;

import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveDecoration;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ArchiveDecorationRepository extends JpaRepository<ArchiveDecoration, Long> {

    /**
     * {@code zOrder} 오름차순으로 돌려준다. 메서드 이름 파생 쿼리
     * ({@code findByArchiveOrderByZOrderAsc})로는 안 된다 — Spring Data의 속성 이름
     * 추출이 {@code java.beans.Introspector.decapitalize()}와 같은 규칙을 따라서,
     * 앞 두 글자가 모두 대문자인 "ZOrder"를 소문자화하지 않고 그대로 둬 실제 필드
     * {@code zOrder}를 못 찾는다(실제 Testcontainers 테스트로 확인). JPQL을 직접 쓴다.
     */
    @Query("SELECT d FROM ArchiveDecoration d WHERE d.archive = :archive ORDER BY d.zOrder ASC")
    List<ArchiveDecoration> findByArchiveOrderByZOrderAsc(@Param("archive") Archive archive);

    long countByArchive(Archive archive);
}
