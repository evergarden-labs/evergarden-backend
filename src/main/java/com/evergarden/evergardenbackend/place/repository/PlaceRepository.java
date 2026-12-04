package com.evergarden.evergardenbackend.place.repository;

import com.evergarden.evergardenbackend.place.entity.Place;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PlaceRepository extends JpaRepository<Place, Long> {

    Optional<Place> findByContentId(String contentId);

    /**
     * {@code keyword}·{@code regionCode}·{@code contentTypeId} 모두 선택 조건이다(PLAN-06).
     * {@code filterByRegion}이 {@code false}면 {@code regionCodes}는 무시된다 — JPQL의
     * {@code IN} 절에 {@code null} 컬렉션을 바인딩할 수 없어 빈 리스트 + 플래그로 우회한다.
     *
     * <p>{@code keyword}가 없으면 {@code null}이 그대로 넘어온다. Hibernate가 {@code CONCAT}
     * 안의 {@code :keyword}를 다른 타입 정보 없이 {@code null}로만 바인딩하면 PostgreSQL에
     * {@code bytea}로 보내 {@code lower(bytea) 함수가 없다}는 오류가 난다(iOS 프론트가
     * {@code GET /places/search?regionCode=...}(키워드 없이)에서 500으로 확인) — {@code CAST}로
     * 타입을 명시해서 피한다.
     *
     * <p>{@code ORDER BY}가 없으면 PostgreSQL이 저장된 순서를 그대로 쓴다 — {@code getPlace}가
     * 상세를 채우며 그 행을 갱신하면 순서가 밀려서, 페이지를 넘기는 동안 같은 장소가 두 번
     * 나오거나 빠지는 문제가 있었다(iOS 프론트 확인). {@code id}까지 더해 완전히 결정적으로
     * 만든다 — {@code title}만으로는 동명 장소가 있으면 그 사이에서 또 순서가 안 정해진다.
     */
    @Query("""
            SELECT p FROM Place p
            WHERE (:keyword IS NULL OR LOWER(p.title) LIKE LOWER(CONCAT('%', CAST(:keyword AS string), '%')))
              AND (:filterByRegion = false OR p.region.code IN :regionCodes)
              AND (:contentTypeId IS NULL OR p.contentTypeId = :contentTypeId)
            ORDER BY p.title, p.id
            """)
    Page<Place> search(
            @Param("keyword") String keyword,
            @Param("filterByRegion") boolean filterByRegion,
            @Param("regionCodes") List<String> regionCodes,
            @Param("contentTypeId") String contentTypeId,
            Pageable pageable);

    /** 반경 검색용 대략의 사각 범위 안에 있는 장소들. 정확한 거리 계산은 서비스에서 한다. */
    List<Place> findByLatBetweenAndLngBetween(BigDecimal minLat, BigDecimal maxLat, BigDecimal minLng, BigDecimal maxLng);
}
