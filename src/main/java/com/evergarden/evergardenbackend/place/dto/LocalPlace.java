package com.evergarden.evergardenbackend.place.dto;

/**
 * 카카오 로컬로 찾은 생활 장소 (아파트 · 학교 · 가게 · 주소). 명세의 {@code LocalPlace} 스키마.
 *
 * @param name     장소 이름. 주소로 찾았으면 주소
 * @param address  도로명 주소가 있으면 도로명, 없으면 지번
 * @param category 카카오 분류 마지막 단계("아파트", "카페"). 주소로 찾았으면 null
 */
public record LocalPlace(String name, String address, String category, double lat, double lng) {
}
