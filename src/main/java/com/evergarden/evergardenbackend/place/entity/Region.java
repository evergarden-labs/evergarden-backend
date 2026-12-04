package com.evergarden.evergardenbackend.place.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 시/도 · 시군구 마스터.
 *
 * <p>콘텐츠랩 코드를 자체 코드로 바꾸지 않고 그대로 기본키로 쓴다(ADR-004).
 * 법정동 코드({@code ldongCode2}의 {@code lDongRegnCd}, 시군구는 여기에
 * {@code lDongSignguCd}를 이어 붙인 값 — {@code docs/place-data-sync.md})라, 장소
 * 동기화가 받는 {@code areaBasedList2} 응답의 같은 필드를 매핑 없이 바로 조인할 수
 * 있어야 해서다. 그래서 이 엔티티만 {@code Long} 대신 {@code String} 식별자를 쓴다.
 */
@Entity
@Getter
@Table(name = "regions")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Region {

    @Id
    @Column(length = 10)
    private String code;

    /** 시군구면 상위 시/도. 시/도는 {@code null} */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_code")
    private Region parent;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private RegionLevel level;

    @Column(nullable = false, length = 50)
    private String name;

    /** 지도 이동과 근사 판정용 중심 좌표. PostGIS를 쓰지 않는다(ADR-027) */
    @Column(name = "center_lat", nullable = false, precision = 10, scale = 7)
    private BigDecimal centerLat;

    @Column(name = "center_lng", nullable = false, precision = 10, scale = 7)
    private BigDecimal centerLng;

    @Column(name = "synced_at", nullable = false)
    private LocalDateTime syncedAt;

    @Builder
    private Region(String code, Region parent, RegionLevel level, String name,
                   BigDecimal centerLat, BigDecimal centerLng, LocalDateTime syncedAt) {
        this.code = code;
        this.parent = parent;
        this.level = level;
        this.name = name;
        this.centerLat = centerLat;
        this.centerLng = centerLng;
        this.syncedAt = syncedAt;
    }

    /** 콘텐츠랩에서 다시 받아 갱신한다. 코드는 바꾸지 않는다. */
    public void sync(String name, BigDecimal centerLat, BigDecimal centerLng, LocalDateTime syncedAt) {
        this.name = name;
        this.centerLat = centerLat;
        this.centerLng = centerLng;
        this.syncedAt = syncedAt;
    }

    /**
     * 이 지역이 속한 시/도. 이미 시/도면 자기 자신, 시군구면 {@code parent}(ADR-065).
     *
     * <p>지역 전용 정원 오브젝트는 시/도 단위로 설계돼 있는데, 방문 인증은
     * 콘텐츠랩이 준 가장 가까운 관광지의 지역코드를 그대로 쓰다 보니 시군구로 판정되는
     * 경우가 훨씬 많다({@link com.evergarden.evergardenbackend.map.service.RegionDeterminationService}).
     * 둘을 그대로 매칭하면 시/도에 등록된 오브젝트가 영영 안 뽑힌다 — 보상 판정 쪽에서만
     * 이 메서드로 시/도까지 올려서 찾아야 한다.
     */
    public Region sido() {
        return level == RegionLevel.SIDO ? this : parent;
    }
}
