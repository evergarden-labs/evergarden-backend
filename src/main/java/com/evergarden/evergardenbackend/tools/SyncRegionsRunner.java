package com.evergarden.evergardenbackend.tools;

import com.evergarden.evergardenbackend.place.service.RegionSyncResult;
import com.evergarden.evergardenbackend.place.service.RegionSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * {@code regions} 테이블 최초 시딩(또는 드문 재실행)을 한 번 실행하는 도구
 * (docs/place-data-sync.md). {@code RegionSyncService}는 어느 컨트롤러·스케줄러도
 * 호출하지 않아, 평소 애플리케이션 실행 경로에는 전혀 끼지 않는 {@code sync-regions}
 * 프로파일로만 활성화한다.
 *
 * <pre>
 *   SPRING_PROFILES_ACTIVE=dev,sync-regions ./gradlew bootRun
 * </pre>
 */
@Component
@Profile("sync-regions")
@RequiredArgsConstructor
public class SyncRegionsRunner implements CommandLineRunner {

    private final RegionSyncService regionSyncService;

    @Override
    public void run(String... args) {
        RegionSyncResult result = regionSyncService.syncAll();
        System.out.println();
        System.out.println("지역 동기화 완료: " + result);
        System.out.println();
        System.exit(0);
    }
}
