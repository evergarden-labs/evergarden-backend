package com.evergarden.evergardenbackend.archive.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationCreateRequest;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationResponse;
import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationUpdateRequest;
import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveDecoration;
import com.evergarden.evergardenbackend.archive.entity.ArchiveLayout;
import com.evergarden.evergardenbackend.archive.entity.ArchiveTheme;
import com.evergarden.evergardenbackend.archive.repository.ArchiveDecorationRepository;
import com.evergarden.evergardenbackend.archive.repository.ArchiveRepository;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.media.service.MediaMapper;
import com.evergarden.evergardenbackend.media.service.MediaStorageService;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

/** 아카이브 꾸미기 스티커·깃발 붙이기·옮기기·떼기(ARCH-19·20). */
class ArchiveDecorationServiceTest {

    private static final Long USER_ID = 1L;

    private final ArchiveRepository archiveRepository = mock(ArchiveRepository.class);
    private final ArchiveDecorationRepository decorationRepository = mock(ArchiveDecorationRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ArchiveAccessGuard accessGuard = mock(ArchiveAccessGuard.class);
    private final ArchiveMapper archiveMapper =
            new ArchiveMapper(new MediaMapper(mock(MediaStorageService.class)));
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private final ArchiveDecorationService service = new ArchiveDecorationService(
            archiveRepository, decorationRepository, userRepository, accessGuard, archiveMapper, eventPublisher);

    private Archive archive;
    private User creator;

    @BeforeEach
    void setUp() {
        User owner = User.builder().nickname("주인").build();
        ReflectionTestUtils.setField(owner, "id", USER_ID);
        archive = Archive.builder().owner(owner).title("t").theme(ArchiveTheme.POLAROID)
                .designKey("polaroid_white").build();
        ReflectionTestUtils.setField(archive, "id", 10L);
        given(archiveRepository.findById(10L)).willReturn(Optional.of(archive));

        creator = User.builder().nickname("주인").build();
        ReflectionTestUtils.setField(creator, "id", USER_ID);
        given(userRepository.getReferenceById(USER_ID)).willReturn(creator);
    }

    private ArchiveLayout layout() {
        return new ArchiveLayout(0.2, 0.3, 0.1, 0.1, 0);
    }

    // ── add ──────────────────────────────────────────────────────

    @Test
    @DisplayName("정상 추가는 zOrder를 1부터 자동 부여하고 editable 검사를 거친다")
    void 추가_정상() {
        given(decorationRepository.countByArchive(archive)).willReturn(0L);

        ArchiveDecorationResponse response = service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", layout()));

        verify(accessGuard).checkEditable(archive, USER_ID);
        assertThat(response.stickerKey()).isEqualTo("st_heart");
        assertThat(response.zOrder()).isEqualTo((short) 1);
        assertThat(response.createdByUserId()).isEqualTo(USER_ID);
    }

    @Test
    @DisplayName("x·y·width·height가 0~1을 벗어나면 INVALID_REQUEST")
    void 추가_레이아웃_범위초과() {
        ArchiveLayout outOfRange = new ArchiveLayout(1.5, 0.3, 0.1, 0.1, 0);

        assertThatThrownBy(() -> service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", outOfRange)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REQUEST);
        verify(decorationRepository, never()).save(any());
    }

    @Test
    @DisplayName("rotation이 -180~180을 벗어나면 INVALID_REQUEST")
    void 추가_회전_범위초과() {
        ArchiveLayout outOfRange = new ArchiveLayout(0.2, 0.3, 0.1, 0.1, 200);

        assertThatThrownBy(() -> service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", outOfRange)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("page가 음수거나 99를 넘으면 INVALID_REQUEST(ADR-076)")
    void 추가_page_범위초과() {
        ArchiveLayout negativePage = new ArchiveLayout(0.2, 0.3, 0.1, 0.1, 0, -1);
        assertThatThrownBy(() -> service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", negativePage)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REQUEST);

        ArchiveLayout tooLargePage = new ArchiveLayout(0.2, 0.3, 0.1, 0.1, 0, 100);
        assertThatThrownBy(() -> service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", tooLargePage)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REQUEST);
    }

    @Test
    @DisplayName("이미 100개면 더 못 붙인다 — INVALID_REQUEST")
    void 추가_최대개수초과() {
        given(decorationRepository.countByArchive(archive)).willReturn(100L);

        assertThatThrownBy(() -> service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", layout())))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REQUEST);
        verify(decorationRepository, never()).save(any());
    }

    @Test
    @DisplayName("종료된 공동 편집이면 COLLABORATION_CLOSED — 사진 편집과 같은 가드")
    void 추가_종료된공동편집() {
        doThrow(new BusinessException(ErrorCode.COLLABORATION_CLOSED))
                .when(accessGuard).checkEditable(archive, USER_ID);

        assertThatThrownBy(() -> service.add(
                USER_ID, 10L, new ArchiveDecorationCreateRequest("st_heart", layout())))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.COLLABORATION_CLOSED);
    }

    // ── update ───────────────────────────────────────────────────

    @Test
    @DisplayName("보낸 필드가 없으면 INVALID_REQUEST — 권한도 안 본다")
    void 수정_빈요청() {
        assertThatThrownBy(() -> service.update(
                USER_ID, 10L, 100L, new ArchiveDecorationUpdateRequest(null, null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.INVALID_REQUEST);
        verify(archiveRepository, never()).findById(any());
    }

    @Test
    @DisplayName("다른 아카이브의 스티커면 ARCHIVE_DECORATION_NOT_FOUND")
    void 수정_다른아카이브소속() {
        Archive otherArchive = Archive.builder().owner(archive.getOwner()).title("other")
                .theme(ArchiveTheme.POLAROID).designKey("polaroid_white").build();
        ReflectionTestUtils.setField(otherArchive, "id", 999L);
        ArchiveDecoration decoration = ArchiveDecoration.builder()
                .archive(otherArchive).stickerKey("st_heart").layout(layout()).zOrder((short) 1)
                .createdBy(creator).build();
        ReflectionTestUtils.setField(decoration, "id", 100L);
        given(decorationRepository.findById(100L)).willReturn(Optional.of(decoration));

        assertThatThrownBy(() -> service.update(
                USER_ID, 10L, 100L, new ArchiveDecorationUpdateRequest(layout(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.ARCHIVE_DECORATION_NOT_FOUND);
    }

    @Test
    @DisplayName("없는 스티커면 ARCHIVE_DECORATION_NOT_FOUND")
    void 수정_없는스티커() {
        given(decorationRepository.findById(100L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(
                USER_ID, 10L, 100L, new ArchiveDecorationUpdateRequest(layout(), null)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.ARCHIVE_DECORATION_NOT_FOUND);
    }

    @Test
    @DisplayName("정상 수정은 위치와 순서를 바꾼다")
    void 수정_정상() {
        ArchiveDecoration decoration = ArchiveDecoration.builder()
                .archive(archive).stickerKey("st_heart").layout(layout()).zOrder((short) 1)
                .createdBy(creator).build();
        ReflectionTestUtils.setField(decoration, "id", 100L);
        given(decorationRepository.findById(100L)).willReturn(Optional.of(decoration));
        ArchiveLayout moved = new ArchiveLayout(0.5, 0.5, 0.2, 0.2, 45);

        ArchiveDecorationResponse response = service.update(
                USER_ID, 10L, 100L, new ArchiveDecorationUpdateRequest(moved, (short) 3));

        assertThat(response.layout()).isEqualTo(moved);
        assertThat(response.zOrder()).isEqualTo((short) 3);
    }

    // ── remove ───────────────────────────────────────────────────

    @Test
    @DisplayName("정상 삭제는 editable 검사를 거치고 리포지토리에서 지운다")
    void 삭제_정상() {
        ArchiveDecoration decoration = ArchiveDecoration.builder()
                .archive(archive).stickerKey("st_heart").layout(layout()).zOrder((short) 1)
                .createdBy(creator).build();
        ReflectionTestUtils.setField(decoration, "id", 100L);
        given(decorationRepository.findById(100L)).willReturn(Optional.of(decoration));

        service.remove(USER_ID, 10L, 100L);

        verify(accessGuard).checkEditable(archive, USER_ID);
        verify(decorationRepository).delete(decoration);
    }

    @Test
    @DisplayName("없는 아카이브면 ARCHIVE_NOT_FOUND")
    void 삭제_없는아카이브() {
        given(archiveRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.remove(USER_ID, 999L, 100L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.ARCHIVE_NOT_FOUND);
    }
}
