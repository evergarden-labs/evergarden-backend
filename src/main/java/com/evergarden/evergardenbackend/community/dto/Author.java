package com.evergarden.evergardenbackend.community.dto;

import com.evergarden.evergardenbackend.user.entity.User;

/**
 * 명세의 {@code Author} 스키마.
 *
 * <p>{@code profileImageUrl}은 호출하는 쪽이 {@code MediaMapper.presignProfileUrl()}로
 * 미리 구한 값을 넘겨야 한다(ADR-068) — {@code User.profileMedia}가 URL이 아니라
 * Media 참조라서, 이 레코드만으로는 presign을 할 수 없다.
 */
public record Author(Long userId, String nickname, String profileImageUrl) {

    public static Author of(User user, String profileImageUrl) {
        return new Author(user.getId(), user.getNickname(), profileImageUrl);
    }
}
