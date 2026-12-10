package com.evergarden.evergardenbackend.place.service;

import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.place.client.KakaoLocalClient;
import com.evergarden.evergardenbackend.place.client.dto.KakaoKeywordResponse;
import com.evergarden.evergardenbackend.place.dto.LocalPlace;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;

/**
 * 타임캡슐 열릴 장소 찾기 — 카카오 로컬 키워드 검색, 비면 주소 검색.
 *
 * <p>카카오 REST 키는 서버에만 둔다. 결과는 저장하지 않고 그대로 돌려준다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalPlaceSearchService {

    static final int SIZE = 15;

    private final KakaoLocalClient kakaoLocalClient;

    public List<LocalPlace> search(String query, Double lat, Double lng) {
        String trimmed = query.strip();
        try {
            List<LocalPlace> places = kakaoLocalClient.searchKeyword(trimmed, lat, lng, SIZE).stream()
                    .map(LocalPlaceSearchService::fromKeyword)
                    .toList();
            if (!places.isEmpty()) {
                return places;
            }
            return kakaoLocalClient.searchAddresses(trimmed, SIZE).stream()
                    .map(doc -> new LocalPlace(doc.addressName(), doc.addressName(), null,
                            Double.parseDouble(doc.y()), Double.parseDouble(doc.x())))
                    .toList();
        } catch (RestClientException | NumberFormatException e) {
            log.warn("카카오 장소 검색 실패: {}", e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.PLACE_SEARCH_UNAVAILABLE);
        }
    }

    private static LocalPlace fromKeyword(KakaoKeywordResponse.Document doc) {
        String road = doc.roadAddressName();
        String address = road != null && !road.isBlank() ? road : doc.addressName();
        String category = doc.categoryName();
        if (category != null && category.contains(">")) {
            category = category.substring(category.lastIndexOf('>') + 1).strip();
        }
        return new LocalPlace(doc.placeName(), address, category == null || category.isBlank() ? null : category,
                Double.parseDouble(doc.y()), Double.parseDouble(doc.x()));
    }
}
