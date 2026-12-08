package com.evergarden.evergardenbackend.media.service;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 안 쓰는 미디어를 매일 새벽에 지운다(ADR-078). 사용자가 적은 시간대로 잡았고,
 * 자정 근처의 다른 배치(타임캡슐 해제 · 탈퇴 익명화)와 겹치지 않게 했다.
 */
@Component
@RequiredArgsConstructor
public class MediaCleanupScheduler {

    private static final Logger log = LoggerFactory.getLogger(MediaCleanupScheduler.class);

    private final MediaCleanupService mediaCleanupService;

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    public void deleteUnusedMedia() {
        int count = mediaCleanupService.deleteUnused();
        log.info("안 쓰는 미디어 정리 배치 완료 — {}건 삭제", count);
    }
}
