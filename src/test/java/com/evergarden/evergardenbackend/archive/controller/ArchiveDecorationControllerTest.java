package com.evergarden.evergardenbackend.archive.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evergarden.evergardenbackend.archive.dto.ArchiveDecorationResponse;
import com.evergarden.evergardenbackend.archive.service.ArchiveDecorationService;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.global.exception.GlobalExceptionHandler;
import com.evergarden.evergardenbackend.global.security.AuthPrincipal;
import com.evergarden.evergardenbackend.global.security.Role;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** `@Valid` 검증과 서비스 위임만 확인한다(ARCH-19·20). 권한 자체는 {@code SecurityConfigTest}가 검증한다. */
class ArchiveDecorationControllerTest {

    private final ArchiveDecorationService archiveDecorationService = mock(ArchiveDecorationService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ArchiveDecorationController(archiveDecorationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        new AuthPrincipal(1L, Role.USER), null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("stickerKey 형식이 틀리면 INVALID_REQUEST — 서비스를 부르지 않는다")
    void 추가_형식오류() throws Exception {
        mvc.perform(post("/archives/1/decorations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"stickerKey":"Heart","layout":{"x":0.1,"y":0.1,"width":0.1,"height":0.1,"rotation":0}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
        verifyNoInteractions(archiveDecorationService);
    }

    @Test
    @DisplayName("layout이 없으면 INVALID_REQUEST")
    void 추가_레이아웃_누락() throws Exception {
        mvc.perform(post("/archives/1/decorations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"stickerKey":"st_heart"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("정상 요청은 서비스에 위임하고 결과를 그대로 돌려준다")
    void 추가_정상() throws Exception {
        given(archiveDecorationService.add(eq(1L), eq(1L), any()))
                .willReturn(mock(ArchiveDecorationResponse.class));

        mvc.perform(post("/archives/1/decorations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"stickerKey":"st_heart","layout":{"x":0.1,"y":0.1,"width":0.1,"height":0.1,"rotation":0}}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("보내지 않은 필드가 없다는 검증은 서비스가 하므로, 서비스가 던진 오류가 그대로 전달된다")
    void 수정_서비스예외_전달() throws Exception {
        given(archiveDecorationService.update(eq(1L), eq(1L), eq(2L), any()))
                .willThrow(new BusinessException(ErrorCode.INVALID_REQUEST));

        mvc.perform(patch("/archives/1/decorations/2")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    @DisplayName("없는 스티커를 수정하면 서비스의 404가 그대로 전달된다")
    void 수정_없는스티커() throws Exception {
        given(archiveDecorationService.update(eq(1L), eq(1L), eq(99L), any()))
                .willThrow(new BusinessException(ErrorCode.ARCHIVE_DECORATION_NOT_FOUND));

        mvc.perform(patch("/archives/1/decorations/99")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"zOrder":2}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ARCHIVE_DECORATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("삭제는 빈 성공 봉투를 돌려준다")
    void 삭제_성공() throws Exception {
        mvc.perform(delete("/archives/1/decorations/2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").doesNotExist());
    }
}
