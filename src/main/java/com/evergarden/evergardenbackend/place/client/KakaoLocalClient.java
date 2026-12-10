package com.evergarden.evergardenbackend.place.client;

import com.evergarden.evergardenbackend.place.client.dto.Coordinate;
import com.evergarden.evergardenbackend.place.client.dto.KakaoAddressResponse;
import com.evergarden.evergardenbackend.place.client.dto.KakaoKeywordResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * 카카오 로컬 API 호출.
 *
 * <ul>
 *   <li>주소로 좌표 변환 — {@code Region.centerLat}·{@code centerLng}를 채우는 최초 1회 시딩
 *       ({@code docs/place-data-sync.md} 3절). TourAPI 법정동코드엔 좌표가 없어서다. 시/도만으로
 *       검색하면 결과가 부정확할 수 있어, 시군구는 호출하는 쪽에서 "시/도명 + 시군구명"을 합쳐 넘겨야 한다.</li>
 *   <li>키워드·주소로 장소 찾기 — 타임캡슐 열릴 장소 고르기. 관광지만 있는 {@code places} 테이블엔
 *       아파트·학교·가게 같은 생활 장소가 없어서다.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class KakaoLocalClient {

    private final RestClient kakaoLocalRestClient;

    /** 주소·지역명으로 좌표를 찾는다. 결과가 없으면 빈 값. */
    public Optional<Coordinate> searchAddress(String query) {
        KakaoAddressResponse response = kakaoLocalRestClient.get()
                .uri(uriBuilder -> uriBuilder.path("/search/address.json")
                        .queryParam("query", query)
                        .build())
                .retrieve()
                .body(KakaoAddressResponse.class);
        if (response == null || response.documents().isEmpty()) {
            return Optional.empty();
        }
        KakaoAddressResponse.Document first = response.documents().get(0);
        return Optional.of(new Coordinate(new BigDecimal(first.y()), new BigDecimal(first.x())));
    }

    /**
     * 키워드로 장소를 찾는다 (카카오맵 검색과 같은 결과). 기준 좌표를 주면 가까운 곳부터.
     *
     * @param size 1~15 (카카오 한 쪽 최대)
     */
    public List<KakaoKeywordResponse.Document> searchKeyword(String query, Double lat, Double lng, int size) {
        KakaoKeywordResponse response = kakaoLocalRestClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path("/search/keyword.json")
                            .queryParam("query", query)
                            .queryParam("size", size);
                    if (lat != null && lng != null) {
                        uriBuilder.queryParam("y", lat).queryParam("x", lng).queryParam("sort", "accuracy");
                    }
                    return uriBuilder.build();
                })
                .retrieve()
                .body(KakaoKeywordResponse.class);
        return response == null || response.documents() == null ? List.of() : response.documents();
    }

    /** 주소("테헤란로 123", "역삼동 737")로 찾는다 — 키워드 검색이 비었을 때 쓴다. */
    public List<KakaoAddressResponse.Document> searchAddresses(String query, int size) {
        KakaoAddressResponse response = kakaoLocalRestClient.get()
                .uri(uriBuilder -> uriBuilder.path("/search/address.json")
                        .queryParam("query", query)
                        .queryParam("size", size)
                        .build())
                .retrieve()
                .body(KakaoAddressResponse.class);
        return response == null || response.documents() == null ? List.of() : response.documents();
    }
}
