package com.evergarden.evergardenbackend.media.service;

import com.evergarden.evergardenbackend.media.entity.Media;
import com.evergarden.evergardenbackend.media.repository.MediaRepository;

import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 아무 데서도 쓰지 않는 미디어를 S3와 DB에서 지운다(ADR-078).
 *
 * <p>사진이 더 쓰이지 않게 되는 순간(아카이브에서 빼기 · 아카이브 삭제 · 타임캡슐 삭제 ·
 * 프로필 사진 바꾸기 · 올리다 끊긴 업로드)은 여러 곳에 흩어져 있고, 같은 사진을 여러 곳에서
 * 함께 쓸 수도 있다(ADR-056). 그때그때 지우는 대신 하루 한 번 "어디에도 걸려 있지 않은 것"을
 * 모아 지운다 — 앱(iOS · 안드로이드)은 아무것도 하지 않아도 된다.
 *
 * <p>만든 지 {@link #GRACE_HOURS}시간이 안 된 것은 건드리지 않는다. 앱은 올린 직후에
 * 아카이브 · 타임캡슐에 담으므로, 막 올려 아직 담기 전인 사진을 지우지 않기 위한 여유다.
 *
 * <p>한 묶음마다 S3를 먼저 지우고 DB 행을 지운다({@link MediaService#delete}와 같은 순서 ·
 * 같은 이유). 묶음마다 따로 커밋되도록 이 클래스에는 트랜잭션을 걸지 않는다 — 하나로 묶으면
 * 뒤 묶음이 실패했을 때 앞 묶음의 DB 행만 되살아나, S3 파일 없는 행이 생긴다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MediaCleanupService {

    /** 만든 뒤 이만큼 지나야 지운다 */
    static final int GRACE_HOURS = 24;

    /** 원본 + 썸네일이라 키는 최대 두 배 — S3 DeleteObjects 한 번의 한도(1000개) 안에 들어간다 */
    static final int BATCH_SIZE = 500;

    private final MediaRepository mediaRepository;
    private final MediaStorageService storageService;

    /** @return 지운 미디어 수. S3 삭제가 실패하면 그 묶음부터는 남겨 두고 다음 날 다시 시도한다 */
    public int deleteUnused() {
        int deleted = 0;
        while (true) {
            List<Long> ids = mediaRepository.findUnusedIds(GRACE_HOURS, BATCH_SIZE);
            if (ids.isEmpty()) {
                return deleted;
            }
            List<String> keys = new ArrayList<>(ids.size() * 2);
            for (Media media : mediaRepository.findAllById(ids)) {
                keys.add(media.getStorageKey());
                if (media.getThumbnailKey() != null) {
                    keys.add(media.getThumbnailKey());
                }
            }
            try {
                storageService.delete(keys);
            } catch (RuntimeException e) {
                // 같은 묶음을 다시 고르게 되므로 여기서 멈춘다. DB 행이 남아 있어 다음 날 다시 찾을 수 있다
                log.warn("안 쓰는 미디어 S3 삭제 실패 — {}건은 남겨 두고 다음에 다시 시도합니다", ids.size(), e);
                return deleted;
            }
            mediaRepository.deleteAllByIdInBatch(ids);
            deleted += ids.size();
            if (ids.size() < BATCH_SIZE) {
                return deleted;
            }
        }
    }
}
