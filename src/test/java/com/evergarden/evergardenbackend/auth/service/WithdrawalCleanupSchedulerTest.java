package com.evergarden.evergardenbackend.auth.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 스케줄러가 서비스를 부르는지만 확인한다 — 날짜 계산 자체는 {@code AuthServiceTest}에서 다룬다. */
class WithdrawalCleanupSchedulerTest {

    private final AuthService authService = mock(AuthService.class);
    private final WithdrawalCleanupScheduler scheduler = new WithdrawalCleanupScheduler(authService);

    @Test
    @DisplayName("익명화 배치를 호출한다")
    void 배치_호출() {
        given(authService.anonymizeExpiredWithdrawals(any())).willReturn(0);

        scheduler.anonymizeExpiredWithdrawals();

        verify(authService).anonymizeExpiredWithdrawals(any());
    }
}
