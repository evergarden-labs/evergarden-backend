package com.evergarden.evergardenbackend.timecapsule.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.global.response.CursorPage;
import com.evergarden.evergardenbackend.global.util.CursorCodec;
import com.evergarden.evergardenbackend.media.dto.MediaResponse;
import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.entity.MediaStatus;
import com.evergarden.evergardenbackend.media.entity.MediaType;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;
import com.evergarden.evergardenbackend.media.service.MediaMapper;
import com.evergarden.evergardenbackend.notification.entity.NotificationTargetType;
import com.evergarden.evergardenbackend.notification.entity.NotificationType;
import com.evergarden.evergardenbackend.notification.service.NotificationService;
import com.evergarden.evergardenbackend.timecapsule.dto.LocationUnlockCheckRequest;
import com.evergarden.evergardenbackend.timecapsule.dto.TimeCapsuleCreateRequest;
import com.evergarden.evergardenbackend.timecapsule.dto.TimeCapsuleDetail;
import com.evergarden.evergardenbackend.timecapsule.dto.TimeCapsuleSummary;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsule;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleMedia;
import com.evergarden.evergardenbackend.timecapsule.entity.UnlockType;
import com.evergarden.evergardenbackend.timecapsule.repository.TimeCapsuleMediaRepository;
import com.evergarden.evergardenbackend.timecapsule.repository.TimeCapsuleRepository;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

/** 타임캡슐 생성·조회(TC-01·03·06)의 해제 조건 검증·미디어 확인·내용 노출 규칙을 확인한다. */
class TimeCapsuleServiceTest {

    private static final Long USER_ID = 1L;
    private static final Long STRANGER_ID = 9L;

    private final TimeCapsuleRepository timeCapsuleRepository = mock(TimeCapsuleRepository.class);
    private final TimeCapsuleMediaRepository timeCapsuleMediaRepository = mock(TimeCapsuleMediaRepository.class);
    private final MediaRepository mediaRepository = mock(MediaRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final TimeCapsuleAccessGuard accessGuard = new TimeCapsuleAccessGuard();
    private final MediaMapper mediaMapper = mock(MediaMapper.class);
    private final TimeCapsuleMapper timeCapsuleMapper = new TimeCapsuleMapper(mediaMapper);
    private final NotificationService notificationService = mock(NotificationService.class);

    private final TimeCapsuleService timeCapsuleService = new TimeCapsuleService(
            timeCapsuleRepository, timeCapsuleMediaRepository, mediaRepository, userRepository,
            accessGuard, timeCapsuleMapper, mediaMapper, notificationService);

    private User author;

    @BeforeEach
    void setUp() {
        author = user(USER_ID);
        given(userRepository.getReferenceById(USER_ID)).willReturn(author);
    }

    private User user(Long id) {
        User user = User.builder().nickname("여행자").build();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private Media readyMedia(Long id, Long uploaderId) {
        Media media = Media.builder().uploader(user(uploaderId)).type(MediaType.IMAGE)
                .storageKey("key" + id).sizeBytes(1L).build();
        ReflectionTestUtils.setField(media, "id", id);
        ReflectionTestUtils.setField(media, "status", MediaStatus.READY);
        return media;
    }

    private TimeCapsuleCreateRequest dateRequest(LocalDate unlockDate, List<Long> mediaIds) {
        return new TimeCapsuleCreateRequest("제주 여행 기억", "그날의 기억", UnlockType.DATE,
                unlockDate, null, null, null, null, mediaIds, null);
    }

    private TimeCapsuleCreateRequest locationRequest(Double lat, Double lng, Integer radius) {
        return new TimeCapsuleCreateRequest("제주 여행 기억", "그날의 기억", UnlockType.LOCATION,
                null, lat, lng, radius, "한라산", null, null);
    }

    // ── 해제 조건 검증 ───────────────────────────────────────

    @Test
    @DisplayName("DATE인데 unlockDate가 없으면 INVALID_UNLOCK_CONDITION")
    void DATE_날짜없음() {
        TimeCapsuleCreateRequest request = dateRequest(null, null);

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_UNLOCK_CONDITION);
        verify(timeCapsuleRepository, never()).save(any());
    }

    @Test
    @DisplayName("DATE인데 과거 날짜면 INVALID_REQUEST")
    void DATE_과거날짜() {
        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now().minusDays(1), null);

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("DATE인데 오늘 날짜면 INVALID_REQUEST — 오늘보다 뒤여야 한다")
    void DATE_오늘날짜() {
        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now(), null);

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("LOCATION인데 좌표·반경 중 하나라도 없으면 INVALID_UNLOCK_CONDITION")
    void LOCATION_필드누락() {
        TimeCapsuleCreateRequest request = locationRequest(37.5, null, 100);

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_UNLOCK_CONDITION);
    }

    @Test
    @DisplayName("DATE인데 위치 필드까지 같이 보내면 INVALID_UNLOCK_CONDITION — 명세의 \"둘 다 보내면\" 케이스")
    void DATE인데_위치필드도_같이보냄() {
        TimeCapsuleCreateRequest request = new TimeCapsuleCreateRequest(
                "제주 여행 기억", "그날의 기억", UnlockType.DATE,
                LocalDate.now().plusDays(30), 37.5, 126.9, 100, null, null, null);

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_UNLOCK_CONDITION);
        verify(timeCapsuleRepository, never()).save(any());
    }

    @Test
    @DisplayName("LOCATION인데 unlockDate까지 같이 보내면 INVALID_UNLOCK_CONDITION — 명세의 \"둘 다 보내면\" 케이스")
    void LOCATION인데_날짜필드도_같이보냄() {
        TimeCapsuleCreateRequest request = new TimeCapsuleCreateRequest(
                "제주 여행 기억", "그날의 기억", UnlockType.LOCATION,
                LocalDate.now().plusDays(30), 37.5, 126.9, 100, "한라산", null, null);

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_UNLOCK_CONDITION);
        verify(timeCapsuleRepository, never()).save(any());
    }

    // ── 미디어 검증 ──────────────────────────────────────────

    @Test
    @DisplayName("업로드 미완료(READY 아님) 미디어를 담으면 MEDIA_NOT_FOUND")
    void 미디어_READY아님() {
        Media pending = Media.builder().uploader(author).type(MediaType.IMAGE)
                .storageKey("key").sizeBytes(1L).build();
        ReflectionTestUtils.setField(pending, "id", 10L);
        given(mediaRepository.findAllById(List.of(10L))).willReturn(List.of(pending));

        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now().plusDays(30), List.of(10L));

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.MEDIA_NOT_FOUND);
    }

    @Test
    @DisplayName("남이 올린 미디어를 담으면 403이 아니라 MEDIA_NOT_FOUND — 명세에 403이 없다")
    void 미디어_남의것() {
        Media othersMedia = readyMedia(10L, 2L);
        given(mediaRepository.findAllById(List.of(10L))).willReturn(List.of(othersMedia));

        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now().plusDays(30), List.of(10L));

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.MEDIA_NOT_FOUND);
    }

    // ── 정상 생성 ────────────────────────────────────────────

    @Test
    @DisplayName("정상 생성은 SEALED 상태이고, 만든 직후에도 content·media는 안 담긴다")
    void 정상생성_DATE() {
        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now().plusDays(30), null);

        TimeCapsuleDetail result = timeCapsuleService.create(USER_ID, request);

        assertThat(result.status().name()).isEqualTo("SEALED");
        assertThat(result.content()).isNull();
        assertThat(result.media()).isEmpty();
        assertThat(result.thumbnailUrl()).isNull();
        assertThat(result.unlockCondition().satisfied()).isFalse();
        verify(timeCapsuleRepository).save(any());
    }

    @Test
    @DisplayName("정상 생성(LOCATION)은 unlockCondition에 좌표·반경·장소이름을 담는다")
    void 정상생성_LOCATION() {
        TimeCapsuleCreateRequest request = locationRequest(37.5, 126.9, 100);

        TimeCapsuleDetail result = timeCapsuleService.create(USER_ID, request);

        assertThat(result.unlockCondition().type()).isEqualTo(UnlockType.LOCATION);
        assertThat(result.unlockCondition().lat()).isEqualTo(37.5);
        assertThat(result.unlockCondition().radiusMeters()).isEqualTo(100);
        assertThat(result.unlockCondition().placeName()).isEqualTo("한라산");
    }

    @Test
    @DisplayName("mediaIds를 담으면 순서대로 TimeCapsuleMedia가 만들어진다")
    void 정상생성_미디어첨부() {
        Media media1 = readyMedia(10L, USER_ID);
        Media media2 = readyMedia(11L, USER_ID);
        given(mediaRepository.findAllById(List.of(10L, 11L))).willReturn(List.of(media1, media2));

        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now().plusDays(30), List.of(10L, 11L));
        timeCapsuleService.create(USER_ID, request);

        ArgumentCaptor<List<TimeCapsuleMedia>> captor = ArgumentCaptor.forClass(List.class);
        verify(timeCapsuleMediaRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(2);
        assertThat(captor.getValue().get(0).getSortOrder()).isEqualTo((short) 1);
        assertThat(captor.getValue().get(1).getSortOrder()).isEqualTo((short) 2);
    }

    @Test
    @DisplayName("mediaIds에 같은 id가 중복되면 하나로 본다")
    void 정상생성_미디어중복() {
        Media media1 = readyMedia(10L, USER_ID);
        given(mediaRepository.findAllById(List.of(10L))).willReturn(List.of(media1));

        TimeCapsuleCreateRequest request = dateRequest(LocalDate.now().plusDays(30), List.of(10L, 10L, 10L));
        timeCapsuleService.create(USER_ID, request);

        ArgumentCaptor<List<TimeCapsuleMedia>> captor = ArgumentCaptor.forClass(List.class);
        verify(timeCapsuleMediaRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
    }

    // ── 조회(TC-03·06) ───────────────────────────────────────

    private TimeCapsule capsule(Long id) {
        TimeCapsule capsule = TimeCapsule.sealUntilDate(author, author, "제목", "내용", LocalDate.now().plusDays(10));
        ReflectionTestUtils.setField(capsule, "id", id);
        return capsule;
    }

    @Test
    @DisplayName("없는 캡슐을 조회하면 TIME_CAPSULE_NOT_FOUND")
    void 조회_없는캡슐() {
        given(timeCapsuleRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> timeCapsuleService.get(USER_ID, 99L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TIME_CAPSULE_NOT_FOUND);
    }

    @Test
    @DisplayName("남의 캡슐을 조회하면 403 — 받는 사람도 보낸 사람도 아니다")
    void 조회_남의캡슐() {
        TimeCapsule capsule = capsule(5L);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        assertThatThrownBy(() -> timeCapsuleService.get(STRANGER_ID, 5L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_RESOURCE_OWNER);
    }

    @Test
    @DisplayName("봉인 상태면 content·media·thumbnailUrl이 전부 비어 있다 — 내용이 새면 안 된다")
    void 조회_봉인상태() {
        TimeCapsule capsule = capsule(5L);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        TimeCapsuleDetail result = timeCapsuleService.get(USER_ID, 5L);

        assertThat(result.content()).isNull();
        assertThat(result.media()).isEmpty();
        assertThat(result.thumbnailUrl()).isNull();
        org.mockito.Mockito.verifyNoInteractions(mediaMapper);
    }

    @Test
    @DisplayName("열어본 캡슐은 content·media·thumbnailUrl이 채워진다")
    void 조회_열어본캡슐() {
        TimeCapsule capsule = capsule(5L);
        capsule.open(java.time.LocalDateTime.now());
        Media media = readyMedia(10L, USER_ID);
        TimeCapsuleMedia item = new TimeCapsuleMedia(capsule, media, (short) 1);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));
        given(timeCapsuleMediaRepository.findByCapsuleOrderBySortOrderAsc(capsule)).willReturn(List.of(item));
        given(mediaMapper.toResponse(media)).willReturn(new MediaResponse(
                10L, MediaStatus.READY, MediaType.IMAGE, "http://example.com/1.jpg", null,
                100, 100, null, 1L, null, null, null, null));

        TimeCapsuleDetail result = timeCapsuleService.get(USER_ID, 5L);

        assertThat(result.content()).isEqualTo("내용");
        assertThat(result.media()).hasSize(1);
        assertThat(result.thumbnailUrl()).isEqualTo("http://example.com/1.jpg");
    }

    // ── 목록(TC-02) ──────────────────────────────────────────

    @Test
    @DisplayName("목록이 비어 있으면 hasNext=false, nextCursor=null")
    void 목록_없음() {
        given(timeCapsuleRepository.findAllByOwner(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.isNull(), any())).willReturn(List.of());

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.list(USER_ID, null, 20);

        assertThat(page.items()).isEmpty();
        assertThat(page.meta().hasNext()).isFalse();
        assertThat(page.meta().nextCursor()).isNull();
    }

    @Test
    @DisplayName("size+1개가 돌아오면 hasNext=true이고, 마지막 항목의 id로 다음 커서를 만든다")
    void 목록_다음페이지있음() {
        List<TimeCapsule> twoOfThree = List.of(capsule(3L), capsule(2L), capsule(1L));
        given(timeCapsuleRepository.findAllByOwner(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.eq(PageRequest.of(0, 3))))
                .willReturn(twoOfThree);

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.list(USER_ID, null, 2);

        assertThat(page.items()).hasSize(2);
        assertThat(page.meta().hasNext()).isTrue();
        assertThat(page.meta().nextCursor()).isEqualTo(CursorCodec.encode(2L));
    }

    @Test
    @DisplayName("목록 항목은 열리는 조건의 날짜·장소 이름을 담는다 — 날짜 캡슐은 장소가, 장소 캡슐은 날짜가 null")
    void 목록_열리는조건() {
        LocalDate unlockDate = LocalDate.now().plusDays(10);
        TimeCapsule byDate = capsule(2L);
        TimeCapsule byPlace = TimeCapsule.sealAtPlace(author, author, "바다", "내용",
                new java.math.BigDecimal("35.1587"), new java.math.BigDecimal("129.1604"), 300, "해운대해수욕장");
        ReflectionTestUtils.setField(byPlace, "id", 1L);
        given(timeCapsuleRepository.findAllByOwner(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.isNull(), any())).willReturn(List.of(byDate, byPlace));

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.list(USER_ID, null, 20);

        assertThat(page.items().get(0).unlockDate()).isEqualTo(unlockDate);
        assertThat(page.items().get(0).placeName()).isNull();
        assertThat(page.items().get(1).unlockDate()).isNull();
        assertThat(page.items().get(1).placeName()).isEqualTo("해운대해수욕장");
    }

    @Test
    @DisplayName("봉인 상태 항목은 목록에서도 thumbnailUrl이 null이다 — 미디어를 조회하지 않는다")
    void 목록_봉인상태_썸네일없음() {
        TimeCapsule sealed = capsule(1L);
        given(timeCapsuleRepository.findAllByOwner(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.isNull(), any())).willReturn(List.of(sealed));

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.list(USER_ID, null, 20);

        assertThat(page.items().get(0).thumbnailUrl()).isNull();
        org.mockito.Mockito.verifyNoInteractions(timeCapsuleMediaRepository);
    }

    @Test
    @DisplayName("열어본 항목은 목록에서 첫 미디어로 thumbnailUrl을 채운다")
    void 목록_열어본항목_썸네일채움() {
        TimeCapsule opened = capsule(1L);
        opened.open(LocalDateTime.now());
        Media media = readyMedia(10L, USER_ID);
        TimeCapsuleMedia item = new TimeCapsuleMedia(opened, media, (short) 1);
        given(timeCapsuleRepository.findAllByOwner(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.isNull(), any())).willReturn(List.of(opened));
        given(timeCapsuleMediaRepository.findByCapsuleOrderBySortOrderAsc(opened)).willReturn(List.of(item));
        given(mediaMapper.toResponse(media)).willReturn(new MediaResponse(
                10L, MediaStatus.READY, MediaType.IMAGE, "http://example.com/1.jpg", null,
                100, 100, null, 1L, null, null, null, null));

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.list(USER_ID, null, 20);

        assertThat(page.items().get(0).thumbnailUrl()).isEqualTo("http://example.com/1.jpg");
    }

    // ── 열어본 목록(TC-06) ────────────────────────────────────

    @Test
    @DisplayName("열어본 목록이 비어 있으면 hasNext=false, nextCursor=null")
    void 열어본목록_없음() {
        given(timeCapsuleRepository.findOpenedByOwner(org.mockito.ArgumentMatchers.eq(USER_ID), any()))
                .willReturn(List.of());

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.listOpened(USER_ID, null, 20);

        assertThat(page.items()).isEmpty();
        assertThat(page.meta().hasNext()).isFalse();
    }

    @Test
    @DisplayName("열어본 목록의 커서는 왕복한다 — (openedAt, id) 둘 다 다음 요청에 그대로 실려간다")
    void 열어본목록_커서왕복() {
        TimeCapsule opened1 = capsule(2L);
        opened1.open(LocalDateTime.of(2026, 1, 2, 10, 0));
        TimeCapsule opened2 = capsule(1L);
        opened2.open(LocalDateTime.of(2026, 1, 1, 10, 0));
        given(timeCapsuleRepository.findOpenedByOwner(org.mockito.ArgumentMatchers.eq(USER_ID),
                org.mockito.ArgumentMatchers.eq(PageRequest.of(0, 2))))
                .willReturn(List.of(opened1, opened2));

        CursorPage<TimeCapsuleSummary> firstPage = timeCapsuleService.listOpened(USER_ID, null, 1);
        assertThat(firstPage.meta().hasNext()).isTrue();
        String nextCursor = firstPage.meta().nextCursor();

        ArgumentCaptor<LocalDateTime> openedAtCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<Long> idCaptor = ArgumentCaptor.forClass(Long.class);
        given(timeCapsuleRepository.findOpenedByOwnerAfter(org.mockito.ArgumentMatchers.eq(USER_ID),
                openedAtCaptor.capture(), idCaptor.capture(), any())).willReturn(List.of(opened2));

        timeCapsuleService.listOpened(USER_ID, nextCursor, 1);

        assertThat(openedAtCaptor.getValue()).isEqualTo(LocalDateTime.of(2026, 1, 2, 10, 0));
        assertThat(idCaptor.getValue()).isEqualTo(2L);
    }

    @Test
    @DisplayName("깨진 커서 문자열이면 INVALID_REQUEST")
    void 열어본목록_잘못된커서() {
        assertThatThrownBy(() -> timeCapsuleService.listOpened(USER_ID, "not-a-valid-cursor!!", 20))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_REQUEST);
    }

    // ── 열기(TC-05) ──────────────────────────────────────────

    @Test
    @DisplayName("없는 캡슐을 열면 TIME_CAPSULE_NOT_FOUND")
    void 열기_없는캡슐() {
        given(timeCapsuleRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> timeCapsuleService.open(USER_ID, 99L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TIME_CAPSULE_NOT_FOUND);
    }

    @Test
    @DisplayName("남의 캡슐을 열면 403 — 받는 사람도 보낸 사람도 아니다")
    void 열기_남의캡슐() {
        TimeCapsule capsule = capsule(5L);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        assertThatThrownBy(() -> timeCapsuleService.open(STRANGER_ID, 5L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_RESOURCE_OWNER);
    }

    @Test
    @DisplayName("아직 SEALED면 CAPSULE_NOT_UNLOCKABLE — 해제 조건 종류를 details에 담는다")
    void 열기_봉인상태() {
        TimeCapsule capsule = capsule(5L);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        assertThatThrownBy(() -> timeCapsuleService.open(USER_ID, 5L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.CAPSULE_NOT_UNLOCKABLE)
                .satisfies(e -> assertThat(((BusinessException) e).getDetails())
                        .containsEntry("unlockType", UnlockType.DATE));
    }

    @Test
    @DisplayName("이미 OPENED면 CAPSULE_ALREADY_OPENED — 대신 GET을 쓰라는 뜻이다")
    void 열기_이미열림() {
        TimeCapsule capsule = capsule(5L);
        capsule.open(LocalDateTime.now());
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        assertThatThrownBy(() -> timeCapsuleService.open(USER_ID, 5L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.CAPSULE_ALREADY_OPENED);
    }

    @Test
    @DisplayName("UNLOCKABLE이면 정상적으로 열리고, openedAt이 기록되고, 내용이 채워진다")
    void 열기_정상() {
        TimeCapsule capsule = capsule(5L);
        capsule.markUnlockable();
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        TimeCapsuleDetail result = timeCapsuleService.open(USER_ID, 5L);

        assertThat(capsule.isOpened()).isTrue();
        assertThat(result.status().name()).isEqualTo("OPENED");
        assertThat(result.content()).isEqualTo("내용");
        assertThat(result.openedAt()).isNotNull();
    }

    // ── 위치 해제 판정(TC-04) ─────────────────────────────────

    private TimeCapsule locationCapsule(Long id, double lat, double lng, int radiusMeters) {
        TimeCapsule capsule = TimeCapsule.sealAtPlace(author, author, "한라산 기억", "그날의 기억",
                java.math.BigDecimal.valueOf(lat), java.math.BigDecimal.valueOf(lng), radiusMeters, "한라산");
        ReflectionTestUtils.setField(capsule, "id", id);
        return capsule;
    }

    @Test
    @DisplayName("반경 안에 들어오면 UNLOCKABLE로 바뀌고, 알림을 보내고, 결과에 담긴다")
    void 위치판정_반경안() {
        TimeCapsule capsule = locationCapsule(1L, 33.3617, 126.5292, 500);
        given(timeCapsuleRepository.findByOwner_IdAndUnlockTypeAndStatusAndRecipientDeletedAtIsNull(
                USER_ID, UnlockType.LOCATION, com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.SEALED))
                .willReturn(List.of(capsule));

        List<TimeCapsuleSummary> result = timeCapsuleService.checkLocationUnlock(
                USER_ID, new LocationUnlockCheckRequest(33.3617, 126.5292));

        assertThat(result).hasSize(1);
        assertThat(capsule.isUnlockable()).isTrue();
        verify(notificationService).notify(eq(author), eq(NotificationType.CAPSULE_UNLOCK), any(), any(),
                eq(NotificationTargetType.TIME_CAPSULE), eq(1L));
    }

    @Test
    @DisplayName("반경 밖이면 상태가 안 바뀌고, 알림도 안 가고, 결과도 비어 있다")
    void 위치판정_반경밖() {
        TimeCapsule capsule = locationCapsule(1L, 33.3617, 126.5292, 100);
        given(timeCapsuleRepository.findByOwner_IdAndUnlockTypeAndStatusAndRecipientDeletedAtIsNull(
                USER_ID, UnlockType.LOCATION, com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.SEALED))
                .willReturn(List.of(capsule));

        List<TimeCapsuleSummary> result = timeCapsuleService.checkLocationUnlock(
                USER_ID, new LocationUnlockCheckRequest(37.5665, 126.9780));

        assertThat(result).isEmpty();
        assertThat(capsule.isUnlockable()).isFalse();
        org.mockito.Mockito.verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("여러 캡슐 중 조건을 만족한 것만 결과에 담긴다")
    void 위치판정_일부만만족() {
        TimeCapsule near = locationCapsule(1L, 33.3617, 126.5292, 500);
        TimeCapsule far = locationCapsule(2L, 37.5665, 126.9780, 100);
        given(timeCapsuleRepository.findByOwner_IdAndUnlockTypeAndStatusAndRecipientDeletedAtIsNull(
                USER_ID, UnlockType.LOCATION, com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.SEALED))
                .willReturn(List.of(near, far));

        List<TimeCapsuleSummary> result = timeCapsuleService.checkLocationUnlock(
                USER_ID, new LocationUnlockCheckRequest(33.3617, 126.5292));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).capsuleId()).isEqualTo(1L);
    }

    @Test
    @DisplayName("경계값 — 거리가 반경과 정확히 같으면 해제된다(<= 판정)")
    void 위치판정_경계값_반경과_같으면_해제() {
        double baseLat = 37.5665;
        double baseLng = 126.9780;
        double targetLat = 37.5700;
        double targetLng = 126.9780;
        long exactDistance = com.evergarden.evergardenbackend.trip.service.GeoDistance.metersBetween(
                java.math.BigDecimal.valueOf(baseLat), java.math.BigDecimal.valueOf(baseLng),
                java.math.BigDecimal.valueOf(targetLat), java.math.BigDecimal.valueOf(targetLng));
        TimeCapsule capsule = locationCapsule(1L, baseLat, baseLng, (int) exactDistance);
        given(timeCapsuleRepository.findByOwner_IdAndUnlockTypeAndStatusAndRecipientDeletedAtIsNull(
                USER_ID, UnlockType.LOCATION, com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.SEALED))
                .willReturn(List.of(capsule));

        List<TimeCapsuleSummary> result = timeCapsuleService.checkLocationUnlock(
                USER_ID, new LocationUnlockCheckRequest(targetLat, targetLng));

        assertThat(result).hasSize(1);
        assertThat(capsule.isUnlockable()).isTrue();
    }

    @Test
    @DisplayName("경계값 — 거리가 반경보다 1m만 더 멀어도 해제되지 않는다")
    void 위치판정_경계값_반경보다_1m_멀면_실패() {
        double baseLat = 37.5665;
        double baseLng = 126.9780;
        double targetLat = 37.5700;
        double targetLng = 126.9780;
        long exactDistance = com.evergarden.evergardenbackend.trip.service.GeoDistance.metersBetween(
                java.math.BigDecimal.valueOf(baseLat), java.math.BigDecimal.valueOf(baseLng),
                java.math.BigDecimal.valueOf(targetLat), java.math.BigDecimal.valueOf(targetLng));
        TimeCapsule capsule = locationCapsule(1L, baseLat, baseLng, (int) exactDistance - 1);
        given(timeCapsuleRepository.findByOwner_IdAndUnlockTypeAndStatusAndRecipientDeletedAtIsNull(
                USER_ID, UnlockType.LOCATION, com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.SEALED))
                .willReturn(List.of(capsule));

        List<TimeCapsuleSummary> result = timeCapsuleService.checkLocationUnlock(
                USER_ID, new LocationUnlockCheckRequest(targetLat, targetLng));

        assertThat(result).isEmpty();
        assertThat(capsule.isUnlockable()).isFalse();
    }

    // ── 날짜 해제 배치(TC-04 날짜 쪽) ──────────────────────────

    @Test
    @DisplayName("unlockDate가 오늘이거나 지난 SEALED 캡슐만 UNLOCKABLE로 바뀌고, 각각 알림이 간다")
    void 날짜배치_정상() {
        TimeCapsule due1 = capsule(1L);
        TimeCapsule due2 = capsule(2L);
        given(timeCapsuleRepository.findByUnlockTypeAndStatusAndUnlockDateLessThanEqualAndRecipientDeletedAtIsNull(
                UnlockType.DATE, com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsuleStatus.SEALED,
                LocalDate.of(2026, 1, 1)))
                .willReturn(List.of(due1, due2));

        int count = timeCapsuleService.unlockDueDateCapsules(LocalDate.of(2026, 1, 1));

        assertThat(count).isEqualTo(2);
        assertThat(due1.isUnlockable()).isTrue();
        assertThat(due2.isUnlockable()).isTrue();
        verify(notificationService, org.mockito.Mockito.times(2))
                .notify(any(), eq(NotificationType.CAPSULE_UNLOCK), any(), any(),
                        eq(NotificationTargetType.TIME_CAPSULE), any());
    }

    @Test
    @DisplayName("대상이 없으면 0을 돌려주고 알림도 안 간다")
    void 날짜배치_대상없음() {
        given(timeCapsuleRepository.findByUnlockTypeAndStatusAndUnlockDateLessThanEqualAndRecipientDeletedAtIsNull(
                any(), any(), any())).willReturn(List.of());

        int count = timeCapsuleService.unlockDueDateCapsules(LocalDate.of(2026, 1, 1));

        assertThat(count).isZero();
        org.mockito.Mockito.verifyNoInteractions(notificationService);
    }

    // ── 삭제(TC-07) ──────────────────────────────────────────

    @Test
    @DisplayName("없는 캡슐을 삭제하면 TIME_CAPSULE_NOT_FOUND")
    void 삭제_없는캡슐() {
        given(timeCapsuleRepository.findById(99L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> timeCapsuleService.delete(USER_ID, 99L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TIME_CAPSULE_NOT_FOUND);
    }

    @Test
    @DisplayName("남의 캡슐을 삭제하면 403 — 받는 사람도 보낸 사람도 아니다")
    void 삭제_남의캡슐() {
        TimeCapsule capsule = capsule(5L);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        assertThatThrownBy(() -> timeCapsuleService.delete(STRANGER_ID, 5L))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_RESOURCE_OWNER);
    }

    @Test
    @DisplayName("봉인 상태에서도 삭제할 수 있고, 행을 실제로 지운다")
    void 삭제_정상() {
        TimeCapsule capsule = capsule(5L);
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        timeCapsuleService.delete(USER_ID, 5L);

        verify(timeCapsuleRepository).delete(capsule);
    }

    // ── 받는 사람 (docs/capsule-recipient-review.md) ─────────

    private TimeCapsuleCreateRequest sendTo(Long recipientUserId) {
        return new TimeCapsuleCreateRequest("제주 여행 기억", "그날의 기억", UnlockType.DATE,
                LocalDate.now().plusDays(30), null, null, null, null, null, recipientUserId);
    }

    private User friend(Long id, String nickname) {
        User user = User.builder().nickname(nickname).build();
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    @Test
    @DisplayName("다른 사람에게 보내면 그 사람이 받는 사람이 되고, 받았어요 알림이 간다")
    void 다른사람에게_보내기() {
        User recipient = friend(2L, "바다정원사");
        given(userRepository.findById(2L)).willReturn(java.util.Optional.of(recipient));

        TimeCapsuleDetail result = timeCapsuleService.create(USER_ID, sendTo(2L));

        ArgumentCaptor<TimeCapsule> saved = ArgumentCaptor.forClass(TimeCapsule.class);
        verify(timeCapsuleRepository).save(saved.capture());
        assertThat(saved.getValue().getOwner()).isSameAs(recipient);
        assertThat(saved.getValue().getSender()).isSameAs(author);
        assertThat(result.sender().userId()).isEqualTo(USER_ID);
        assertThat(result.recipient().nickname()).isEqualTo("바다정원사");
        assertThat(result.content()).isNull();
        verify(notificationService).notify(eq(recipient), eq(NotificationType.CAPSULE_RECEIVED), any(), any(),
                eq(NotificationTargetType.TIME_CAPSULE), any());
    }

    @Test
    @DisplayName("받는 사람을 비우거나 나로 지정하면 나에게 쓰는 캡슐 — 보낸 사람·받는 사람 없이, 알림도 없다")
    void 나에게_쓰기() {
        TimeCapsuleDetail empty = timeCapsuleService.create(USER_ID, sendTo(null));
        TimeCapsuleDetail me = timeCapsuleService.create(USER_ID, sendTo(USER_ID));

        assertThat(empty.sender()).isNull();
        assertThat(empty.recipient()).isNull();
        assertThat(me.sender()).isNull();
        assertThat(me.recipient()).isNull();
        verify(userRepository, never()).findById(any());
        org.mockito.Mockito.verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("없는 회원에게 보내면 USER_NOT_FOUND이고 저장하지 않는다")
    void 없는회원에게_보내기() {
        given(userRepository.findById(9L)).willReturn(java.util.Optional.empty());

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, sendTo(9L)))
                .isInstanceOf(BusinessException.class)
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
        verify(timeCapsuleRepository, never()).save(any());
        org.mockito.Mockito.verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("차단·탈퇴한 회원에게 보내면 USER_NOT_FOUND — 검색 뒤 그 사이 바뀌었을 수 있다")
    void 활성아닌회원에게_보내기() {
        User blocked = friend(3L, "차단됨");
        blocked.block();
        User withdrawn = friend(4L, "탈퇴함");
        withdrawn.withdraw(LocalDateTime.now());
        given(userRepository.findById(3L)).willReturn(java.util.Optional.of(blocked));
        given(userRepository.findById(4L)).willReturn(java.util.Optional.of(withdrawn));

        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, sendTo(3L)))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
        assertThatThrownBy(() -> timeCapsuleService.create(USER_ID, sendTo(4L)))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.USER_NOT_FOUND);
        verify(timeCapsuleRepository, never()).save(any());
    }

    // ── 역할별 조회 · 열기 · 삭제 ─────────────────────────────

    /** 나(USER_ID)가 친구(2L)에게 보낸 캡슐 */
    private TimeCapsule sentToFriend(User friend) {
        TimeCapsule capsule = TimeCapsule.sealUntilDate(author, friend, "편지", "비밀 내용", LocalDate.now().plusDays(10));
        ReflectionTestUtils.setField(capsule, "id", 7L);
        given(timeCapsuleRepository.findById(7L)).willReturn(Optional.of(capsule));
        return capsule;
    }

    @Test
    @DisplayName("보낸 사람도 조회할 수 있지만, 받는 사람이 열기 전에는 내용이 안 보인다")
    void 보낸사람_조회_봉인() {
        sentToFriend(friend(2L, "바다정원사"));

        TimeCapsuleDetail result = timeCapsuleService.get(USER_ID, 7L);

        assertThat(result.title()).isEqualTo("편지");
        assertThat(result.content()).isNull();
        assertThat(result.recipient().nickname()).isEqualTo("바다정원사");
    }

    @Test
    @DisplayName("받는 사람이 연 뒤에는 보낸 사람도 내용을 본다")
    void 보낸사람_조회_열린뒤() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));
        capsule.open(LocalDateTime.now());

        TimeCapsuleDetail result = timeCapsuleService.get(USER_ID, 7L);

        assertThat(result.content()).isEqualTo("비밀 내용");
    }

    @Test
    @DisplayName("보낸 사람은 열 수 없다 — NOT_RESOURCE_OWNER")
    void 보낸사람_열기() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));
        capsule.markUnlockable();

        assertThatThrownBy(() -> timeCapsuleService.open(USER_ID, 7L))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_RESOURCE_OWNER);
        assertThat(capsule.isOpened()).isFalse();
    }

    @Test
    @DisplayName("받는 사람이 열면 보낸 사람에게 열었어요 알림이 간다")
    void 받는사람_열기_알림() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));
        capsule.markUnlockable();

        timeCapsuleService.open(2L, 7L);

        verify(notificationService).notify(eq(author), eq(NotificationType.CAPSULE_OPENED), any(), any(),
                eq(NotificationTargetType.TIME_CAPSULE), eq(7L));
    }

    @Test
    @DisplayName("보낸 사람이 이미 지웠으면 열어도 알리지 않는다")
    void 받는사람_열기_보낸사람지움() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));
        capsule.markUnlockable();
        capsule.deleteForSender(LocalDateTime.now());

        timeCapsuleService.open(2L, 7L);

        org.mockito.Mockito.verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("나에게 쓴 캡슐을 열면 알림이 없다")
    void 나에게쓴캡슐_열기_알림없음() {
        TimeCapsule capsule = capsule(5L);
        capsule.markUnlockable();
        given(timeCapsuleRepository.findById(5L)).willReturn(Optional.of(capsule));

        timeCapsuleService.open(USER_ID, 5L);

        org.mockito.Mockito.verifyNoInteractions(notificationService);
    }

    @Test
    @DisplayName("보낸 사람이 지우면 보낸 사람 목록에서만 빠지고 행은 남는다")
    void 보낸사람_삭제() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));

        timeCapsuleService.delete(USER_ID, 7L);

        assertThat(capsule.getSenderDeletedAt()).isNotNull();
        assertThat(capsule.getRecipientDeletedAt()).isNull();
        verify(timeCapsuleRepository, never()).delete(any());
    }

    @Test
    @DisplayName("받는 사람이 지우면 받는 사람 목록에서만 빠지고 행은 남는다")
    void 받는사람_삭제() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));

        timeCapsuleService.delete(2L, 7L);

        assertThat(capsule.getRecipientDeletedAt()).isNotNull();
        assertThat(capsule.getSenderDeletedAt()).isNull();
        verify(timeCapsuleRepository, never()).delete(any());
    }

    @Test
    @DisplayName("두 사람 다 지우면 행을 실제로 지운다")
    void 둘다_삭제() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));

        timeCapsuleService.delete(2L, 7L);
        timeCapsuleService.delete(USER_ID, 7L);

        verify(timeCapsuleRepository).delete(capsule);
    }

    @Test
    @DisplayName("내 목록에서 지운 캡슐은 나에겐 없는 것 — 조회 · 다시 삭제 모두 TIME_CAPSULE_NOT_FOUND")
    void 지운캡슐_다시접근() {
        TimeCapsule capsule = sentToFriend(friend(2L, "바다정원사"));
        timeCapsuleService.delete(USER_ID, 7L);

        assertThatThrownBy(() -> timeCapsuleService.get(USER_ID, 7L))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TIME_CAPSULE_NOT_FOUND);
        assertThatThrownBy(() -> timeCapsuleService.delete(USER_ID, 7L))
                .hasFieldOrPropertyWithValue("errorCode", ErrorCode.TIME_CAPSULE_NOT_FOUND);
        // 받는 사람은 그대로 본다
        assertThat(timeCapsuleService.get(2L, 7L).title()).isEqualTo("편지");
    }

    @Test
    @DisplayName("보낸 목록은 보낸 사람 기준 쿼리를 쓰고, 봉인 중이면 내용 · 썸네일 없이 받는 사람을 담는다")
    void 보낸목록() {
        User friend = friend(2L, "바다정원사");
        TimeCapsule sent = TimeCapsule.sealUntilDate(author, friend, "편지", "비밀 내용", LocalDate.now().plusDays(10));
        ReflectionTestUtils.setField(sent, "id", 7L);
        given(timeCapsuleRepository.findAllSentBy(eq(USER_ID), org.mockito.ArgumentMatchers.isNull(),
                eq(PageRequest.of(0, 21)))).willReturn(List.of(sent));

        CursorPage<TimeCapsuleSummary> page = timeCapsuleService.listSent(USER_ID, null, 20);

        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).recipient().nickname()).isEqualTo("바다정원사");
        assertThat(page.items().get(0).thumbnailUrl()).isNull();
        assertThat(page.meta().hasNext()).isFalse();
        org.mockito.Mockito.verifyNoInteractions(timeCapsuleMediaRepository);
    }
}
