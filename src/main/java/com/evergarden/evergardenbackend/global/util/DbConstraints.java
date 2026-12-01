package com.evergarden.evergardenbackend.global.util;

import org.springframework.dao.DataIntegrityViolationException;

/**
 * {@code DataIntegrityViolationException} 하나로 여러 UNIQUE 제약을 구분해야 할 때 쓴다.
 *
 * <p>Postgres는 어떤 제약을 어겼는지 에러 메시지에 그대로 담아 보낸다
 * (예: {@code duplicate key value violates unique constraint "users_nickname_uk"}).
 * 이 문자열만 확인하면, 같은 테이블에 나중에 다른 UNIQUE 제약이 추가돼도
 * 그 위반을 엉뚱한 에러 코드로 잘못 분류하지 않는다.
 */
public final class DbConstraints {

    private DbConstraints() {
    }

    public static boolean violates(DataIntegrityViolationException e, String constraintName) {
        String message = e.getMostSpecificCause().getMessage();
        return message != null && message.contains(constraintName);
    }
}
