package com.evergarden.evergardenbackend.archive.entity;

import com.evergarden.evergardenbackend.global.entity.BaseTimeEntity;
import com.evergarden.evergardenbackend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 아카이브에 붙인 스티커·깃발 한 개(ARCH-19·20, ADR-072).
 *
 * <p>{@code archive_items}(사진)와 분리한 테이블이다 — {@code ArchiveItem.media}가
 * {@code NOT NULL}이라 미디어 없는 꾸밈 요소를 같은 테이블에 넣으면 그 제약이 깨진다.
 * 그림은 앱에 내장하고({@code stickerKey}만 저장, ADR-071과 같은 방식), 테마·디자인이
 * 바뀌어도 그대로 유지된다 — 서버가 옮기거나 지우지 않는다.
 */
@Entity
@Getter
@Table(name = "archive_decorations")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ArchiveDecoration extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "archive_id", nullable = false)
    private Archive archive;

    @Column(name = "sticker_key", nullable = false, length = 40)
    private String stickerKey;

    /** 사진과 같은 좌표계 — 캔버스 폭을 1.0으로 본 비율({@link ArchiveLayout} 재사용) */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private ArchiveLayout layout;

    /** 스티커끼리의 앞뒤 순서. 스티커는 항상 사진 위에 그린다(ADR-072) */
    @Column(name = "z_order", nullable = false)
    private short zOrder;

    /** 누가 붙였는지(공동 편집 표시용). POST로만 생성되므로 항상 있다 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Builder
    private ArchiveDecoration(Archive archive, String stickerKey, ArchiveLayout layout,
                              short zOrder, User createdBy) {
        this.archive = archive;
        this.stickerKey = stickerKey;
        this.layout = layout;
        this.zOrder = zOrder;
        this.createdBy = createdBy;
    }

    /** 옮기기·크기·회전·순서 변경. {@code null}인 인자는 그대로 둔다. */
    public void update(ArchiveLayout layout, Short zOrder) {
        if (layout != null) {
            this.layout = layout;
        }
        if (zOrder != null) {
            this.zOrder = zOrder;
        }
    }
}
