package com.evergarden.evergardenbackend.place.client.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** 카카오 로컬 "키워드로 장소 검색" 응답. {@code x}=경도, {@code y}=위도, 둘 다 문자열로 온다. */
public record KakaoKeywordResponse(List<Document> documents) {

    public record Document(
            @JsonProperty("place_name") String placeName,
            @JsonProperty("address_name") String addressName,
            @JsonProperty("road_address_name") String roadAddressName,
            @JsonProperty("category_name") String categoryName,
            String x,
            String y) {
    }
}
