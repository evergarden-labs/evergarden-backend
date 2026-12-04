package com.evergarden.evergardenbackend.place.repository;

import com.evergarden.evergardenbackend.place.entity.Region;
import com.evergarden.evergardenbackend.place.entity.RegionLevel;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface RegionRepository extends JpaRepository<Region, String> {

    /** 시/도 코드 아래의 시군구들(PLAN-06 — 시/도로 검색하면 하위 시군구까지 포함한다). */
    List<Region> findByParent_Code(String parentCode);

    /** 지역 목록 조회. {@code level}·{@code parentCode}가 없으면 그 조건은 걸지 않는다. */
    @Query("""
            SELECT r FROM Region r
            WHERE (:level IS NULL OR r.level = :level)
            AND (:parentCode IS NULL OR r.parent.code = :parentCode)
            ORDER BY r.code ASC
            """)
    List<Region> search(@Param("level") RegionLevel level, @Param("parentCode") String parentCode);
}
