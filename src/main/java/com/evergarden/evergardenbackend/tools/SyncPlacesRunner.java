package com.evergarden.evergardenbackend.tools;

import com.evergarden.evergardenbackend.place.service.PlaceSyncResult;
import com.evergarden.evergardenbackend.place.service.PlaceSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * {@code places} 테이블 최초 시딩(또는 드문 재실행)을 한 번 실행하는 도구
 * (docs/place-data-sync.md 2.2절). {@code PlaceSyncService}는 어느 컨트롤러·스케줄러도
 * 호출하지 않는다 — 매일 도는 {@code PlaceIncrementalSyncScheduler}는 "어제 이후
 * 바뀐 것만" 받아서, 테이블이 비어 있으면 그 스케줄러로는 영원히 안 채워진다.
 * {@code SyncRegionsRunner}와 같은 이유로 평소 실행 경로에 끼지 않는
 * {@code sync-places} 프로파일로만 활성화한다.
 *
 * <p>장소마다 지역을 그 자리에서 조인하므로 {@code regions}가 먼저 채워져 있어야
 * 한다 — {@code sync-regions}를 먼저 돌린 뒤에 돌린다.
 *
 * <pre>
 *   SPRING_PROFILES_ACTIVE=dev,sync-places ./gradlew bootRun
 * </pre>
 */
@Component
@Profile("sync-places")
@RequiredArgsConstructor
public class SyncPlacesRunner implements CommandLineRunner {

    private final PlaceSyncService placeSyncService;

    @Override
    public void run(String... args) {
        PlaceSyncResult result = placeSyncService.syncAll();
        System.out.println();
        System.out.println("장소 동기화 완료: " + result);
        System.out.println();
        System.exit(0);
    }
}
