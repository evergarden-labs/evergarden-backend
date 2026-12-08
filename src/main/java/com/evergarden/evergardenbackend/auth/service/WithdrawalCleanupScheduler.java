package com.evergarden.evergardenbackend.auth.service;

import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 복구 유예가 끝난 탈퇴 회원을 매일 익명화한다(ADR-054). 자정 직후로 잡아
 * 스케줄러가 도는 순간과 "유예 며칠째"의 경계가 거의 어긋나지 않게 한다
 * ({@code TimeCapsuleUnlockScheduler}와 같은 이유).
 */
@Component
@RequiredArgsConstructor
public class WithdrawalCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(WithdrawalCleanupScheduler.class);

    private final AuthService authService;

    /** 시각은 {@code policy.withdrawal.cleanup-cron}. 로컬에서 바로 돌려 볼 때만 바꾼다(기본 매일 00:20). */
    @Scheduled(cron = "${policy.withdrawal.cleanup-cron}", zone = "Asia/Seoul")
    public void anonymizeExpiredWithdrawals() {
        int count = authService.anonymizeExpiredWithdrawals(LocalDateTime.now());
        log.info("탈퇴 유예 만료 익명화 배치 완료 — {}건 처리", count);
    }
}
