package com.evergarden.evergardenbackend.timecapsule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evergarden.evergardenbackend.global.security.JwtTokenProvider;
import com.evergarden.evergardenbackend.global.security.Role;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import com.evergarden.evergardenbackend.media.service.MediaStorageService;
import com.evergarden.evergardenbackend.notification.entity.NotificationType;
import com.evergarden.evergardenbackend.notification.repository.NotificationRepository;
import com.evergarden.evergardenbackend.support.IntegrationTest;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsule;
import com.evergarden.evergardenbackend.timecapsule.repository.TimeCapsuleMediaRepository;
import com.evergarden.evergardenbackend.timecapsule.repository.TimeCapsuleRepository;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 실제 PostgreSQL·스프링 컨텍스트로 봉인→목록 조회→위치 조건 충족→열기→다시 조회까지
 * 전체 흐름을 확인한다. 가장 조심해야 할 지점(봉인 상태에서 내용이 새면 안 됨)을
 * 목 없이 실제 DB 왕복으로 검증하는 게 목적이다.
 *
 * <p>미디어 첨부(TC-01)도 여기서 실제 DB로 확인한다 — {@code TimeCapsuleMedia}가
 * {@code PostLike}와 같은 {@code @EmbeddedId} 선(先)할당 모양이라 Spring Data가
 * {@code save()}에서 {@code merge()}를 쓴다({@code PostLike}에서 실제 버그가 두 번
 * 났던 지점). 목 리포지토리로는 이 경로가 검증되지 않는다.
 *
 * <p>{@code @Transactional}로 각 테스트를 롤백한다({@link com.evergarden.evergardenbackend.media.MediaIntegrationTest}와 같은 이유).
 */
@AutoConfigureMockMvc
@Transactional
class TimeCapsuleIntegrationTest extends IntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired JsonMapper jsonMapper;
    @Autowired JwtTokenProvider tokenProvider;
    @Autowired UserRepository userRepository;
    @Autowired TimeCapsuleRepository timeCapsuleRepository;
    @Autowired TimeCapsuleMediaRepository timeCapsuleMediaRepository;
    @Autowired MediaRepository mediaRepository;
    @Autowired NotificationRepository notificationRepository;
    @Autowired com.evergarden.evergardenbackend.timecapsule.service.TimeCapsuleService timeCapsuleService;

    @MockitoBean MediaStorageService storageService;

    User user;
    String accessToken;

    @BeforeEach
    void setUp() {
        user = userRepository.save(User.builder().nickname("테스터").build());
        accessToken = tokenProvider.issueAccessToken(user.getId(), Role.USER);
    }

    @Test
    @DisplayName("열어본 기록은 실제 DB에서 첫 페이지(커서 없음)와 다음 페이지(커서 있음) 모두 열린 순으로 온다")
    void 열어본기록_페이지() throws Exception {
        mvc.perform(get("/time-capsules/opened").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());

        Long older = openedCapsule("먼저 연 것", LocalDateTime.now().minusDays(2));
        Long newer = openedCapsule("나중에 연 것", LocalDateTime.now().minusDays(1));

        MvcResult first = mvc.perform(get("/time-capsules/opened?size=1").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].capsuleId").value(newer))
                .andExpect(jsonPath("$.meta.hasNext").value(true))
                .andReturn();
        String cursor = jsonMapper.readTree(first.getResponse().getContentAsString()).path("meta").path("nextCursor").asString();

        mvc.perform(get("/time-capsules/opened?size=1&cursor=" + cursor).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].capsuleId").value(older))
                .andExpect(jsonPath("$.meta.hasNext").value(false));
    }

    private Long openedCapsule(String title, LocalDateTime openedAt) {
        TimeCapsule capsule = TimeCapsule.sealUntilDate(user, user, title, "내용", java.time.LocalDate.now().plusDays(1));
        org.springframework.test.util.ReflectionTestUtils.setField(capsule, "status",
                com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.OPENED);
        org.springframework.test.util.ReflectionTestUtils.setField(capsule, "openedAt", openedAt);
        return timeCapsuleRepository.saveAndFlush(capsule).getId();
    }

    @Test
    @DisplayName("봉인→목록 조회(내용 안 샘)→위치 조건 충족→열기→다시 조회(내용 나옴)까지 전체 흐름이 돈다")
    void 위치조건_캡슐_전체흐름() throws Exception {
        MvcResult createResult = mvc.perform(post("/time-capsules")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"한라산 기억","content":"그날의 기억","unlockType":"LOCATION",
                                 "unlockLat":33.3617,"unlockLng":126.5292,"unlockRadiusMeters":500,"placeName":"한라산"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SEALED"))
                .andExpect(jsonPath("$.data.content").doesNotExist())
                .andReturn();
        Long capsuleId = capsuleId(createResult);

        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SEALED"))
                .andExpect(jsonPath("$.data.content").doesNotExist())
                .andExpect(jsonPath("$.data.media").isEmpty());

        mvc.perform(get("/time-capsules").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].capsuleId").value(capsuleId))
                .andExpect(jsonPath("$.data[0].status").value("SEALED"))
                .andExpect(jsonPath("$.data[0].content").doesNotExist());

        mvc.perform(post("/time-capsules/" + capsuleId + "/open").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CAPSULE_NOT_UNLOCKABLE"));

        mvc.perform(post("/time-capsules/unlock-check")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lat":33.3617,"lng":126.5292}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].capsuleId").value(capsuleId))
                .andExpect(jsonPath("$.data[0].status").value("UNLOCKABLE"));

        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UNLOCKABLE"))
                .andExpect(jsonPath("$.data.content").doesNotExist());

        mvc.perform(post("/time-capsules/" + capsuleId + "/open").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPENED"))
                .andExpect(jsonPath("$.data.content").value("그날의 기억"))
                .andExpect(jsonPath("$.data.openedAt").exists());

        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("OPENED"))
                .andExpect(jsonPath("$.data.content").value("그날의 기억"));

        mvc.perform(post("/time-capsules/" + capsuleId + "/open").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("CAPSULE_ALREADY_OPENED"));
    }

    @Test
    @DisplayName("미디어를 담아 만들면 실제로 저장되고, 열었을 때 조회된다")
    void 미디어_첨부_캡슐은_저장되고_열면_보인다() throws Exception {
        Media media = mediaRepository.save(Media.builder()
                .uploader(user).type(com.evergarden.evergardenbackend.media.entity.MediaType.IMAGE)
                .storageKey("key1").sizeBytes(100L).build());
        media.complete(null, 800, 600, null, null, null);
        mediaRepository.save(media);
        given(storageService.presignDownload(anyString()))
                .willAnswer(invocation -> "https://cdn.example.com/" + invocation.getArgument(0));

        MvcResult createResult = mvc.perform(post("/time-capsules")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"한라산 기억","content":"그날의 기억","unlockType":"DATE",
                                 "unlockDate":"2099-01-01","mediaIds":[%d]}
                                """.formatted(media.getId())))
                .andExpect(status().isOk())
                .andReturn();
        Long capsuleId = capsuleId(createResult);

        assertThat(timeCapsuleMediaRepository.findByCapsuleOrderBySortOrderAsc(
                timeCapsuleRepository.findById(capsuleId).orElseThrow())).hasSize(1);

        TimeCapsule capsule = timeCapsuleRepository.findById(capsuleId).orElseThrow();
        capsule.open(LocalDateTime.now());
        timeCapsuleRepository.save(capsule);

        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.media[0].mediaId").value(media.getId()))
                .andExpect(jsonPath("$.data.media[0].url").value("https://cdn.example.com/key1"))
                .andExpect(jsonPath("$.data.thumbnailUrl").value("https://cdn.example.com/key1"));
    }

    @Test
    @DisplayName("삭제하면 실제로 행이 지워져서 조회하면 404다")
    void 삭제하면_행이_사라진다() throws Exception {
        MvcResult createResult = mvc.perform(post("/time-capsules")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"제목","content":"내용","unlockType":"DATE","unlockDate":"2099-01-01"}
                                """))
                .andReturn();
        Long capsuleId = capsuleId(createResult);

        mvc.perform(delete("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());

        assertThat(timeCapsuleRepository.findById(capsuleId)).isEmpty();
        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("TIME_CAPSULE_NOT_FOUND"));
    }

    @Test
    @DisplayName("다른 사람에게 보내면 받는 사람 캡슐이 되고, 받았어요 알림이 실제 DB(종류 CHECK)를 통과해 저장된다")
    void 다른사람에게_보내기() throws Exception {
        User friend = userRepository.save(User.builder().nickname("바다정원사").build());

        MvcResult createResult = mvc.perform(post("/time-capsules")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"너에게","content":"내용","unlockType":"DATE","unlockDate":"2099-01-01",
                                 "recipientUserId":%d}
                                """.formatted(friend.getId())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sender.nickname").value("테스터"))
                .andExpect(jsonPath("$.data.recipient.nickname").value("바다정원사"))
                .andExpect(jsonPath("$.data.content").doesNotExist())
                .andReturn();
        Long capsuleId = capsuleId(createResult);

        TimeCapsule saved = timeCapsuleRepository.findById(capsuleId).orElseThrow();
        assertThat(saved.getOwner().getId()).isEqualTo(friend.getId());
        assertThat(saved.getSender().getId()).isEqualTo(user.getId());
        assertThat(notificationRepository.findAll())
                .anySatisfy(n -> {
                    assertThat(n.getReceiver().getId()).isEqualTo(friend.getId());
                    assertThat(n.getType()).isEqualTo(NotificationType.CAPSULE_RECEIVED);
                });
    }

    @Test
    @DisplayName("없는 회원에게 보내면 404 USER_NOT_FOUND")
    void 없는회원에게_보내기() throws Exception {
        mvc.perform(post("/time-capsules")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"너에게","content":"내용","unlockType":"DATE","unlockDate":"2099-01-01",
                                 "recipientUserId":987654321}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("USER_NOT_FOUND"));
    }

    @Test
    @DisplayName("보낸 캡슐: 보낸 사람은 못 열고, 받는 사람이 열면 열었어요 알림이 저장되고 보낸 사람도 내용을 본다. 각자 지우다 둘 다 지우면 행이 사라진다")
    void 보낸캡슐_열기와_역할별삭제() throws Exception {
        User friend = userRepository.save(User.builder().nickname("바다정원사").build());
        String friendToken = tokenProvider.issueAccessToken(friend.getId(), Role.USER);
        TimeCapsule capsule = TimeCapsule.sealUntilDate(user, friend, "너에게", "비밀 내용", java.time.LocalDate.now().plusDays(1));
        capsule.markUnlockable();
        Long capsuleId = timeCapsuleRepository.saveAndFlush(capsule).getId();

        // 보낸 사람은 볼 수 있지만 내용은 아직 없고, 열 수는 없다
        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("너에게"))
                .andExpect(jsonPath("$.data.content").doesNotExist());
        mvc.perform(post("/time-capsules/" + capsuleId + "/open").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("NOT_RESOURCE_OWNER"));

        // 받는 사람이 열면 보낸 사람에게 알림이 가고, 보낸 사람도 내용을 본다
        mvc.perform(post("/time-capsules/" + capsuleId + "/open").header("Authorization", "Bearer " + friendToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("비밀 내용"));
        notificationRepository.flush();
        assertThat(notificationRepository.findAll())
                .anySatisfy(n -> {
                    assertThat(n.getReceiver().getId()).isEqualTo(user.getId());
                    assertThat(n.getType()).isEqualTo(NotificationType.CAPSULE_OPENED);
                });
        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").value("비밀 내용"));

        // 보낸 사람이 지우면 보낸 사람에겐 404, 받는 사람은 그대로 본다
        mvc.perform(delete("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("TIME_CAPSULE_NOT_FOUND"));
        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + friendToken))
                .andExpect(status().isOk());
        timeCapsuleRepository.flush();
        assertThat(timeCapsuleRepository.findById(capsuleId)).isPresent();

        // 받는 사람까지 지우면 행이 사라진다
        mvc.perform(delete("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + friendToken))
                .andExpect(status().isOk());
        timeCapsuleRepository.flush();
        assertThat(timeCapsuleRepository.findById(capsuleId)).isEmpty();
    }

    @Test
    @DisplayName("받는 사람이 먼저 지워도 보낸 사람은 그대로 보고, 받는 사람에겐 404다")
    void 받는사람이_먼저_지우기() throws Exception {
        User friend = userRepository.save(User.builder().nickname("바다정원사").build());
        String friendToken = tokenProvider.issueAccessToken(friend.getId(), Role.USER);
        Long capsuleId = timeCapsuleRepository.saveAndFlush(
                TimeCapsule.sealUntilDate(user, friend, "너에게", "내용", java.time.LocalDate.now().plusDays(1))).getId();

        mvc.perform(delete("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + friendToken))
                .andExpect(status().isOk());

        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + friendToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("TIME_CAPSULE_NOT_FOUND"));
        mvc.perform(get("/time-capsules/" + capsuleId).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("보낸 캡슐 목록: 다른 사람에게 보낸 것만 최신순으로 — 나에게 쓴 것 · 내가 지운 것 · 남이 나에게 보낸 것은 빠지고, 받는 사람이 지운 건 남는다")
    void 보낸캡슐_목록() throws Exception {
        User friend = userRepository.save(User.builder().nickname("바다정원사").build());
        User other = userRepository.save(User.builder().nickname("숲정원사").build());
        java.time.LocalDate later = java.time.LocalDate.now().plusDays(10);

        TimeCapsule toFriend = timeCapsuleRepository.save(TimeCapsule.sealUntilDate(user, friend, "바다에게", "내용", later));
        TimeCapsule toOther = TimeCapsule.sealUntilDate(user, other, "숲에게", "열린 내용", later);
        toOther.open(LocalDateTime.now());
        toOther.deleteForRecipient(LocalDateTime.now());
        timeCapsuleRepository.save(toOther);
        timeCapsuleRepository.save(TimeCapsule.sealUntilDate(user, user, "나에게", "내용", later));
        TimeCapsule deleted = TimeCapsule.sealUntilDate(user, friend, "지운 것", "내용", later);
        deleted.deleteForSender(LocalDateTime.now());
        timeCapsuleRepository.save(deleted);
        timeCapsuleRepository.saveAndFlush(TimeCapsule.sealUntilDate(friend, user, "받은 것", "내용", later));

        MvcResult first = mvc.perform(get("/time-capsules/sent?size=1").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].capsuleId").value(toOther.getId()))
                .andExpect(jsonPath("$.data[0].recipient.nickname").value("숲정원사"))
                .andExpect(jsonPath("$.meta.hasNext").value(true))
                .andReturn();
        String cursor = jsonMapper.readTree(first.getResponse().getContentAsString()).path("meta").path("nextCursor").asString();

        mvc.perform(get("/time-capsules/sent?size=1&cursor=" + cursor).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].capsuleId").value(toFriend.getId()))
                .andExpect(jsonPath("$.data[0].title").value("바다에게"))
                .andExpect(jsonPath("$.meta.hasNext").value(false));
    }

    @Test
    @DisplayName("받는 사람이 지운 캡슐은 받은 목록 · 열어본 기록 · 마이페이지 개수에서 빠진다")
    void 받는사람이_지운캡슐_목록에서_빠짐() throws Exception {
        User friend = userRepository.save(User.builder().nickname("바다정원사").build());
        java.time.LocalDate later = java.time.LocalDate.now().plusDays(10);
        TimeCapsule kept = timeCapsuleRepository.save(TimeCapsule.sealUntilDate(friend, user, "남긴 것", "내용", later));
        TimeCapsule sealedGone = TimeCapsule.sealUntilDate(friend, user, "지운 봉인", "내용", later);
        sealedGone.deleteForRecipient(LocalDateTime.now());
        timeCapsuleRepository.save(sealedGone);
        TimeCapsule openedGone = TimeCapsule.sealUntilDate(friend, user, "지운 열린 것", "내용", later);
        openedGone.open(LocalDateTime.now());
        openedGone.deleteForRecipient(LocalDateTime.now());
        timeCapsuleRepository.saveAndFlush(openedGone);

        mvc.perform(get("/time-capsules").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].capsuleId").value(kept.getId()));
        mvc.perform(get("/time-capsules/opened").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        mvc.perform(get("/users/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stats.sealedCapsuleCount").value(1));
    }

    @Test
    @DisplayName("받는 사람이 지운 캡슐은 위치 판정 · 날짜 배치에서 열 수 있게 바뀌지 않고 알림도 없다")
    void 받는사람이_지운캡슐_해제판정에서_빠짐() throws Exception {
        User friend = userRepository.save(User.builder().nickname("바다정원사").build());
        TimeCapsule place = TimeCapsule.sealAtPlace(friend, user, "한라산", "내용",
                java.math.BigDecimal.valueOf(33.3617), java.math.BigDecimal.valueOf(126.5292), 500, "한라산");
        place.deleteForRecipient(LocalDateTime.now());
        timeCapsuleRepository.save(place);
        TimeCapsule dated = TimeCapsule.sealUntilDate(friend, user, "날짜", "내용", java.time.LocalDate.now().minusDays(1));
        dated.deleteForRecipient(LocalDateTime.now());
        timeCapsuleRepository.saveAndFlush(dated);
        long notificationsBefore = notificationRepository.count();

        mvc.perform(post("/time-capsules/unlock-check")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"lat":33.3617,"lng":126.5292}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
        timeCapsuleService.unlockDueDateCapsules(java.time.LocalDate.now());

        assertThat(place.isUnlockable()).isFalse();
        assertThat(dated.isUnlockable()).isFalse();
        assertThat(notificationRepository.count()).isEqualTo(notificationsBefore);
    }

    private Long capsuleId(MvcResult result) throws Exception {
        JsonNode root = jsonMapper.readTree(result.getResponse().getContentAsString());
        return root.at("/data/capsuleId").asLong();
    }
}
