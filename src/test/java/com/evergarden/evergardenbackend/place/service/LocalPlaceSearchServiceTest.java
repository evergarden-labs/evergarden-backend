package com.evergarden.evergardenbackend.place.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.place.client.KakaoLocalClient;
import com.evergarden.evergardenbackend.place.client.dto.KakaoAddressResponse;
import com.evergarden.evergardenbackend.place.client.dto.KakaoKeywordResponse;
import com.evergarden.evergardenbackend.place.dto.LocalPlace;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

class LocalPlaceSearchServiceTest {

    private final KakaoLocalClient client = mock(KakaoLocalClient.class);
    private final LocalPlaceSearchService service = new LocalPlaceSearchService(client);

    @Test
    @DisplayName("키워드 결과는 도로명 주소를 먼저 쓰고, 분류는 마지막 단계만 남긴다")
    void 키워드결과() {
        given(client.searchKeyword("래미안", null, null, LocalPlaceSearchService.SIZE)).willReturn(List.of(
                new KakaoKeywordResponse.Document("래미안 아파트", "역삼동 1", "테헤란로 1", "부동산 > 주거시설 > 아파트", "127.01", "37.51"),
                new KakaoKeywordResponse.Document("래미안 상가", "역삼동 2", "", null, "127.02", "37.52")));

        List<LocalPlace> places = service.search("  래미안 ", null, null);

        assertThat(places).containsExactly(
                new LocalPlace("래미안 아파트", "테헤란로 1", "아파트", 37.51, 127.01),
                new LocalPlace("래미안 상가", "역삼동 2", null, 37.52, 127.02));
        verify(client, never()).searchAddresses("래미안", LocalPlaceSearchService.SIZE);
    }

    @Test
    @DisplayName("키워드 결과가 없으면 주소로 다시 찾는다")
    void 주소로다시() {
        given(client.searchKeyword("테헤란로 123", 37.5, 127.0, LocalPlaceSearchService.SIZE)).willReturn(List.of());
        given(client.searchAddresses("테헤란로 123", LocalPlaceSearchService.SIZE)).willReturn(List.of(
                new KakaoAddressResponse.Document("127.03", "37.50", "서울 강남구 테헤란로 123")));

        List<LocalPlace> places = service.search("테헤란로 123", 37.5, 127.0);

        assertThat(places).containsExactly(new LocalPlace("서울 강남구 테헤란로 123", "서울 강남구 테헤란로 123", null, 37.50, 127.03));
    }

    @Test
    @DisplayName("카카오 호출이 실패하면 PLACE_SEARCH_UNAVAILABLE")
    void 실패() {
        given(client.searchKeyword("집", null, null, LocalPlaceSearchService.SIZE)).willThrow(new ResourceAccessException("timeout"));

        assertThatThrownBy(() -> service.search("집", null, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.PLACE_SEARCH_UNAVAILABLE);
    }
}
