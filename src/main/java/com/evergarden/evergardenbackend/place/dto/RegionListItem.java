package com.evergarden.evergardenbackend.place.dto;

import com.evergarden.evergardenbackend.place.entity.Region;
import com.evergarden.evergardenbackend.place.entity.RegionLevel;

/**
 * 명세의 {@code RegionListItem} 스키마(지역 목록 조회). {@link RegionSummary}에
 * {@code parentCode}와 중심 좌표를 더한 모양이다 — 앱이 코드 목록을 미리 받아
 * 일정 생성·검색·피드에서 지역을 고르는 데 쓴다.
 */
public record RegionListItem(
        String code, String name, RegionLevel level,
        String parentCode, double centerLat, double centerLng) {

    public static RegionListItem of(Region region) {
        return new RegionListItem(
                region.getCode(), region.getName(), region.getLevel(),
                region.getParent() != null ? region.getParent().getCode() : null,
                region.getCenterLat().doubleValue(), region.getCenterLng().doubleValue());
    }
}
