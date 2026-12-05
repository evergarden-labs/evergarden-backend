package com.evergarden.evergardenbackend.timecapsule.entity;

import com.evergarden.evergardenbackend.global.entity.BaseTimeEntity;
import com.evergarden.evergardenbackend.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 봉인한 기록(TC-01).
 *
 * <p>해제 조건은 날짜와 위치 중 하나만 채운다. DB에도 CHECK로 강제되어 있어
 * 둘 다 채우거나 둘 다 비우면 저장되지 않는다.
 *
 * <p>{@code owner}는 <b>받는 사람</b>이다. 상태·열기·조건 판정은 받는 사람 한 명 기준이다.
 * 다른 사람에게 보낸 캡슐이면 {@code sender}가 따로 있고, 두 사람은 각자 자기 목록에서만
 * 지운다({@code recipientDeletedAt}·{@code senderDeletedAt}). 나에게 쓴 캡슐이면 둘이 같다
 * (docs/capsule-recipient-review.md).
 */
@Entity
@Getter
@Table(name = "time_capsules")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class TimeCapsule extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 받는 사람 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User owner;

    /** 보낸(만든) 사람. 나에게 쓴 캡슐이면 {@code owner}와 같다 */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false)
    private User sender;

    @Column(nullable = false, length = 60)
    private String title;

    /** {@code OPENED} 전에는 API로 내보내지 않는다 */
    @Column(nullable = false, columnDefinition = "text")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "unlock_type", nullable = false, length = 10)
    private UnlockType unlockType;

    @Column(name = "unlock_date")
    private LocalDate unlockDate;

    @Column(name = "unlock_lat", precision = 10, scale = 7)
    private BigDecimal unlockLat;

    @Column(name = "unlock_lng", precision = 10, scale = 7)
    private BigDecimal unlockLng;

    @Column(name = "unlock_radius_m")
    private Integer unlockRadiusM;

    /** 사용자가 알아볼 수 있게 저장해 둔 장소 이름 */
    @Column(name = "place_name", length = 60)
    private String placeName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private TimeCapsuleStatus status;

    @Column(name = "opened_at")
    private LocalDateTime openedAt;

    /** 받는 사람이 자기 목록에서 지운 때. 보낸 사람 쪽에는 남는다 */
    @Column(name = "recipient_deleted_at")
    private LocalDateTime recipientDeletedAt;

    /** 보낸 사람이 자기 목록에서 지운 때. 받는 사람 쪽에는 남는다 */
    @Column(name = "sender_deleted_at")
    private LocalDateTime senderDeletedAt;

    private TimeCapsule(User sender, User owner, String title, String content, UnlockType unlockType) {
        this.sender = sender;
        this.owner = owner;
        this.title = title;
        this.content = content;
        this.unlockType = unlockType;
        this.status = TimeCapsuleStatus.SEALED;
    }

    /** 날짜가 되면 열리는 캡슐. 서버 배치가 상태를 바꾼다. {@code sender}가 {@code owner}에게 보낸다. */
    public static TimeCapsule sealUntilDate(User sender, User owner, String title, String content,
                                            LocalDate unlockDate) {
        TimeCapsule capsule = new TimeCapsule(sender, owner, title, content, UnlockType.DATE);
        capsule.unlockDate = unlockDate;
        return capsule;
    }

    /**
     * 그 장소에 가면 열리는 캡슐. 받는 사람({@code owner})이 앱을 켤 때 보고한 위치로
     * 판정된다(ADR-026) — 남에게 보냈으면 받는 사람이 그 장소에 가야 열린다.
     */
    public static TimeCapsule sealAtPlace(User sender, User owner, String title, String content,
                                          BigDecimal lat, BigDecimal lng, int radiusMeters, String placeName) {
        TimeCapsule capsule = new TimeCapsule(sender, owner, title, content, UnlockType.LOCATION);
        capsule.unlockLat = lat;
        capsule.unlockLng = lng;
        capsule.unlockRadiusM = radiusMeters;
        capsule.placeName = placeName;
        return capsule;
    }

    /** 해제 조건이 충족됐다(TC-04). 아직 열어본 것은 아니다. */
    public void markUnlockable() {
        if (status == TimeCapsuleStatus.SEALED) {
            this.status = TimeCapsuleStatus.UNLOCKABLE;
        }
    }

    /** 열어본다(TC-05). 이때부터 내용이 조회된다. */
    public void open(LocalDateTime now) {
        this.status = TimeCapsuleStatus.OPENED;
        this.openedAt = now;
    }

    public boolean isOpened() {
        return status == TimeCapsuleStatus.OPENED;
    }

    public boolean isUnlockable() {
        return status == TimeCapsuleStatus.UNLOCKABLE;
    }

    /** 받는 사람인가 (지웠는지는 보지 않는다 — {@link #isVisibleToRecipient(Long)}) */
    public boolean isOwnedBy(Long userId) {
        return owner.getId().equals(userId);
    }

    /** 나에게 쓴 캡슐인가 */
    public boolean isToSelf() {
        return sender.getId().equals(owner.getId());
    }

    /** 다른 사람에게 보낸 캡슐의 보낸 사람인가 (나에게 쓴 캡슐이면 false — 그땐 받는 사람으로 본다) */
    public boolean isSentBy(Long userId) {
        return !isToSelf() && sender.getId().equals(userId);
    }

    /** 받는 사람이 아직 자기 목록에서 지우지 않았고, 이 사용자가 받는 사람인가 */
    public boolean isVisibleToRecipient(Long userId) {
        return isOwnedBy(userId) && recipientDeletedAt == null;
    }

    /** 보낸 사람이 아직 자기 목록에서 지우지 않았고, 이 사용자가 보낸 사람인가 */
    public boolean isVisibleToSender(Long userId) {
        return isSentBy(userId) && senderDeletedAt == null;
    }

    /** 받는 사람이 자기 목록에서 지운다. 보낸 사람 쪽에는 남는다 */
    public void deleteForRecipient(LocalDateTime now) {
        if (recipientDeletedAt == null) {
            this.recipientDeletedAt = now;
        }
    }

    /** 보낸 사람이 자기 목록에서 지운다. 받는 사람 쪽에는 남는다 */
    public void deleteForSender(LocalDateTime now) {
        if (senderDeletedAt == null) {
            this.senderDeletedAt = now;
        }
    }

    /**
     * 이제 아무도 볼 수 없어 행을 실제로 지워도 되는가 — 나에게 쓴 캡슐은 받는 사람이
     * 지우면 끝이고, 남에게 보낸 캡슐은 두 사람이 모두 지워야 한다.
     */
    public boolean isDeletedByEveryone() {
        if (isToSelf()) {
            return recipientDeletedAt != null;
        }
        return recipientDeletedAt != null && senderDeletedAt != null;
    }
}
