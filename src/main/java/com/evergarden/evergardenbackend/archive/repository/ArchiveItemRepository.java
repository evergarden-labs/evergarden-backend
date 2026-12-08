package com.evergarden.evergardenbackend.archive.repository;

import com.evergarden.evergardenbackend.archive.entity.Archive;
import com.evergarden.evergardenbackend.archive.entity.ArchiveItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ArchiveItemRepository extends JpaRepository<ArchiveItem, Long> {

    List<ArchiveItem> findByArchiveOrderBySortOrderAsc(Archive archive);

    long countByArchive(Archive archive);

    /** 미디어 삭제(MEDIA-02) 전에 아카이브에서 쓰이고 있는지 확인한다. */
    boolean existsByMedia_Id(Long mediaId);
}
