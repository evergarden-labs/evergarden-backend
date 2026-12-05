package com.evergarden.evergardenbackend.timecapsule.service;

import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.timecapsule.entity.TimeCapsule;
import org.springframework.stereotype.Component;

/**
 * 타임캡슐에 대한 내 역할을 판별한다. 받는 사람({@code owner})과 보낸 사람({@code sender})이
 * 따로 있어서, 둘 중 누구로 접근했는지에 따라 열 수 있는지 · 지우면 무엇이 지워지는지가 달라진다.
 * 나에게 쓴 캡슐은 항상 받는 사람으로 본다.
 */
@Component
public class TimeCapsuleAccessGuard {

    public enum Role { RECIPIENT, SENDER }

    /**
     * 내 목록에 남아 있는 캡슐이면 그 역할을 돌려준다. 내 목록에서 지운 캡슐은 나에겐 없는 것과
     * 같으니 {@code TIME_CAPSULE_NOT_FOUND}, 처음부터 나와 상관없는 캡슐은 {@code NOT_RESOURCE_OWNER}.
     */
    public Role checkAccess(TimeCapsule capsule, Long userId) {
        if (capsule.isVisibleToRecipient(userId)) {
            return Role.RECIPIENT;
        }
        if (capsule.isVisibleToSender(userId)) {
            return Role.SENDER;
        }
        if (capsule.isOwnedBy(userId) || capsule.isSentBy(userId)) {
            throw new BusinessException(ErrorCode.TIME_CAPSULE_NOT_FOUND);
        }
        throw new BusinessException(ErrorCode.NOT_RESOURCE_OWNER);
    }

    /** 받는 사람만 할 수 있는 일(열기). 보낸 사람은 {@code NOT_RESOURCE_OWNER}. */
    public void checkRecipient(TimeCapsule capsule, Long userId) {
        if (checkAccess(capsule, userId) != Role.RECIPIENT) {
            throw new BusinessException(ErrorCode.NOT_RESOURCE_OWNER);
        }
    }
}
