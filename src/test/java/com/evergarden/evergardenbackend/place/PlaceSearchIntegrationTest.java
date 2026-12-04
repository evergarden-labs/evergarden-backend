package com.evergarden.evergardenbackend.place;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evergarden.evergardenbackend.global.security.JwtTokenProvider;
import com.evergarden.evergardenbackend.global.security.Role;
import com.evergarden.evergardenbackend.place.entity.Place;
import com.evergarden.evergardenbackend.place.entity.Region;
import com.evergarden.evergardenbackend.place.entity.RegionLevel;
import com.evergarden.evergardenbackend.place.repository.PlaceRepository;
import com.evergarden.evergardenbackend.place.repository.RegionRepository;
import com.evergarden.evergardenbackend.support.IntegrationTest;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * 장소 검색(PLAN-06)이 실제 PostgreSQL에서도 동작하는지 확인한다(iOS 프론트 확인 요청으로
 * 발견). {@code PlaceQueryServiceTest}는 {@code PlaceRepository}를 목으로 둬서 못 잡는
 * 문제들이다 — keyword가 없을 때의 Hibernate 타입 추론, {@code ORDER BY} 없을 때의 순서
 * 불안정은 진짜 쿼리를 실행해 봐야만 드러난다.
 */
@AutoConfigureMockMvc
@Transactional
class PlaceSearchIntegrationTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JwtTokenProvider tokenProvider;
    @Autowired UserRepository userRepository;
    @Autowired RegionRepository regionRepository;
    @Autowired PlaceRepository placeRepository;

    String accessToken;
    Region seoul;

    @BeforeEach
    void setUp() {
        User user = userRepository.save(User.builder().nickname("검색테스터").build());
        accessToken = tokenProvider.issueAccessToken(user.getId(), Role.USER);

        seoul = regionRepository.save(Region.builder()
                .code("11").level(RegionLevel.SIDO).name("서울특별시")
                .centerLat(new BigDecimal("37.5665")).centerLng(new BigDecimal("126.9780"))
                .syncedAt(LocalDateTime.now()).build());
    }

    private Place place(String contentId, String title) {
        return placeRepository.save(Place.builder()
                .contentId(contentId).contentTypeId("12").title(title)
                .lat(BigDecimal.ONE).lng(BigDecimal.ONE).region(seoul).syncedAt(LocalDateTime.now()).build());
    }

    @Test
    @DisplayName("keyword 없이 regionCode만으로 검색해도 500이 아니다")
    void 키워드없이_지역만_검색() throws Exception {
        place("c1", "경복궁");

        mvc.perform(get("/places/search?regionCode=11").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("검색 결과는 제목·id 순으로 결정적이다 — 상세조회로 행이 갱신돼도 순서가 안 바뀐다")
    void 검색결과_순서_결정적() throws Exception {
        place("c3", "다산공원");
        Place first = place("c1", "가람공원");
        place("c2", "나래공원");

        // getPlace 라이브 상세조회(PLAN-07)가 하는 것과 같은 UPDATE — 순서에 영향을 주면 안 된다
        first.syncDetail("소개", null, null, null, LocalDateTime.now());
        placeRepository.save(first);

        mvc.perform(get("/places/search?keyword=공원").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].title").value("가람공원"))
                .andExpect(jsonPath("$.data[1].title").value("나래공원"))
                .andExpect(jsonPath("$.data[2].title").value("다산공원"));
    }
}
