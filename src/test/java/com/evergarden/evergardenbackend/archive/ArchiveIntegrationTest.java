package com.evergarden.evergardenbackend.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evergarden.evergardenbackend.global.security.JwtTokenProvider;
import com.evergarden.evergardenbackend.global.security.Role;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import com.evergarden.evergardenbackend.media.service.MediaStorageService;
import com.evergarden.evergardenbackend.support.IntegrationTest;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 실제 PostgreSQL·스프링 컨텍스트로 생성→아이템 추가→기간 계산→복제 흐름 전체를 확인한다.
 *
 * <p>{@link MediaStorageService}(S3)만 목으로 두고 나머지는 전부 진짜 빈이다 — 시큐리티 필터,
 * 검증, 서비스, 리포지토리까지 실제로 엮여 도는지가 목적이다. 미디어는 업로드 흐름을 다시
 * 타지 않고 {@link MediaRepository}로 바로 READY 상태를 만든다 — 그건 {@code MediaIntegrationTest}가
 * 이미 확인했다.
 */
@AutoConfigureMockMvc
@Transactional
class ArchiveIntegrationTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper jsonMapper;
    @Autowired JwtTokenProvider tokenProvider;
    @Autowired UserRepository userRepository;
    @Autowired MediaRepository mediaRepository;
    @Autowired EntityManager entityManager;

    @MockitoBean MediaStorageService storageService;

    User owner;
    String accessToken;

    @BeforeEach
    void setUp() {
        owner = userRepository.save(User.builder().nickname("테스터").build());
        accessToken = tokenProvider.issueAccessToken(owner.getId(), Role.USER);

        given(storageService.presignDownload(anyString()))
                .willAnswer(invocation -> "https://cdn.example.com/" + invocation.getArgument(0));
    }

    @Test
    @DisplayName("생성 → 아이템 추가 → 기간 계산 → 복제까지 전체 흐름이 돈다")
    void 생성부터_복제까지() throws Exception {
        MvcResult createResult = mvc.perform(post("/archives")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"제주 여행","theme":"POLAROID","designKey":"polaroid_white"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.startDate").doesNotExist())
                .andExpect(jsonPath("$.data.itemCount").value(0))
                .andReturn();
        Long archiveId = at(createResult, "/data/archiveId");

        Media early = readyMedia(LocalDateTime.of(2026, 3, 1, 9, 0));
        Media late = readyMedia(LocalDateTime.of(2026, 3, 5, 18, 0));

        MvcResult addResult = mvc.perform(post("/archives/" + archiveId + "/items")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"mediaId":%d},{"mediaId":%d}]}
                                """.formatted(early.getId(), late.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andReturn();
        Long firstItemId = at(addResult, "/data/0/itemId");

        mvc.perform(get("/archives/" + archiveId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.startDate").value("2026-03-01"))
                .andExpect(jsonPath("$.data.endDate").value("2026-03-05"))
                .andExpect(jsonPath("$.data.itemCount").value(2));

        mvc.perform(put("/archives/" + archiveId + "/cover")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("{\"itemId\":" + firstItemId + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.coverImageUrl").exists());

        MvcResult duplicateResult = mvc.perform(post("/archives/" + archiveId + "/duplicate")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("제주 여행"))
                .andExpect(jsonPath("$.data.originArchiveId").value(archiveId))
                .andExpect(jsonPath("$.data.itemCount").value(2))
                .andExpect(jsonPath("$.data.startDate").value("2026-03-01"))
                .andExpect(jsonPath("$.data.endDate").value("2026-03-05"))
                .andReturn();

        JsonNode copy = jsonMapper.readTree(duplicateResult.getResponse().getContentAsString()).at("/data");
        assertThat(copy.at("/archiveId").asLong()).isNotEqualTo(archiveId);
        assertThat(copy.at("/items").size()).isEqualTo(2);
        assertThat(copy.at("/items/0/media/mediaId").asLong()).isEqualTo(early.getId());
        assertThat(copy.at("/items/1/media/mediaId").asLong()).isEqualTo(late.getId());
        assertThat(copy.at("/items/0/isCover").asBoolean())
                .as("원본의 대표 사진 지정도 그대로 복사돼야 한다")
                .isTrue();
    }

    @Test
    @DisplayName("keyword 없이 기간만으로 검색해도 500이 아니다(ARCH-04)")
    void 검색_키워드없이_기간만() throws Exception {
        mvc.perform(get("/archives/search?from=2026-01-01&to=2026-12-31")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isArray());
    }

    @Test
    @DisplayName("layout.page를 지정해 담으면 상세조회에서도 그대로 나온다(ADR-076)")
    void 담기_page_지정() throws Exception {
        Long archiveId = createArchive();
        Media media = readyMedia(LocalDateTime.of(2026, 3, 1, 9, 0));

        mvc.perform(post("/archives/" + archiveId + "/items")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"mediaId":%d,
                                           "layout":{"x":0.1,"y":0.1,"width":0.3,"height":0.3,"rotation":0,"page":2}}]}
                                """.formatted(media.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].layout.page").value(2));

        mvc.perform(get("/archives/" + archiveId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].layout.page").value(2));
    }

    @Test
    @DisplayName("요청에서 page를 빼면 0으로 처리한다(ADR-076)")
    void 담기_page_생략하면_0() throws Exception {
        Long archiveId = createArchive();
        Media media = readyMedia(LocalDateTime.of(2026, 3, 1, 9, 0));

        mvc.perform(post("/archives/" + archiveId + "/items")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"mediaId":%d,
                                           "layout":{"x":0.1,"y":0.1,"width":0.3,"height":0.3,"rotation":0}}]}
                                """.formatted(media.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].layout.page").value(0));
    }

    @Test
    @DisplayName("page가 1보다 음수거나 99를 넘으면 400 INVALID_REQUEST다(ADR-076)")
    void 담기_page_범위초과() throws Exception {
        Long archiveId = createArchive();
        Media media = readyMedia(LocalDateTime.of(2026, 3, 1, 9, 0));

        mvc.perform(post("/archives/" + archiveId + "/items")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"mediaId":%d,
                                           "layout":{"x":0.1,"y":0.1,"width":0.3,"height":0.3,"rotation":0,"page":100}}]}
                                """.formatted(media.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("page가 없는 옛 JSONB 행을 읽어도 0이다 — 마이그레이션 전 데이터와의 호환(ADR-076)")
    void 옛_데이터_page_없이_읽으면_0() throws Exception {
        Long archiveId = createArchive();
        Media media = readyMedia(LocalDateTime.of(2026, 3, 1, 9, 0));

        MvcResult addResult = mvc.perform(post("/archives/" + archiveId + "/items")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"mediaId":%d}]}
                                """.formatted(media.getId())))
                .andReturn();
        Long itemId = at(addResult, "/data/0/itemId");

        // page 필드 자체가 없는 JSONB로 직접 덮어써서, 이 컬럼을 추가하기 전에 저장된 행을 흉내낸다
        entityManager.flush();
        entityManager.createNativeQuery(
                        "UPDATE archive_items SET layout = "
                                + "'{\"x\":0.1,\"y\":0.1,\"width\":0.3,\"height\":0.3,\"rotation\":0}'::jsonb "
                                + "WHERE id = :id")
                .setParameter("id", itemId)
                .executeUpdate();
        entityManager.clear();

        mvc.perform(get("/archives/" + archiveId)
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].layout.page").value(0));
    }

    private Long createArchive() throws Exception {
        MvcResult createResult = mvc.perform(post("/archives")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"쪽 테스트","theme":"POLAROID","designKey":"polaroid_white"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        return at(createResult, "/data/archiveId");
    }

    private Media readyMedia(LocalDateTime takenAt) {
        Media media = Media.builder()
                .uploader(owner)
                .type(MediaType.IMAGE)
                .storageKey("archives/" + owner.getId() + "/original.jpg")
                .sizeBytes(1000L)
                .width(800)
                .height(600)
                .build();
        media.complete(null, 800, 600, takenAt, null, null);
        return mediaRepository.save(media);
    }

    private Long at(MvcResult result, String path) throws Exception {
        return jsonMapper.readTree(result.getResponse().getContentAsString()).at(path).asLong();
    }
}
