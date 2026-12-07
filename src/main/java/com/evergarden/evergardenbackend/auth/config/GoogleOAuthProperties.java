package com.evergarden.evergardenbackend.auth.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code oauth.google.*} 설정값(ADR-062, ADR-077).
 *
 * @param tokenInfoUri 토큰 검증 엔드포인트. 쿼리 파라미터로 {@code access_token}을 실어 부른다
 * @param clientIds    우리 앱의 구글 클라이언트 ID들(iOS · 안드로이드). 응답의 {@code aud}가 이 중 하나와
 *                     같아야 한다. 환경변수 {@code GOOGLE_CLIENT_ID}에 쉼표로 이어 적는다
 */
@ConfigurationProperties("oauth.google")
public record GoogleOAuthProperties(String tokenInfoUri, List<String> clientIds) {

    public GoogleOAuthProperties {
        // 쉼표 앞뒤 공백 · 빈 칸(끝에 붙은 쉼표 등)은 버린다.
        // 하나도 없으면 어떤 구글 토큰도 통과하지 못하니, 조용히 로그인이 다 막히기 전에 기동부터 막는다
        clientIds = clientIds == null ? List.of() : clientIds.stream()
                .map(String::strip)
                .filter(id -> !id.isEmpty())
                .toList();
        if (clientIds.isEmpty()) {
            throw new IllegalStateException("oauth.google.client-ids(GOOGLE_CLIENT_ID)가 비어 있습니다");
        }
    }

    /** 토큰의 {@code aud}가 우리 앱(iOS · 안드로이드) 중 하나에 발급된 것인지 */
    public boolean isOurClient(String aud) {
        return aud != null && clientIds.contains(aud);
    }
}
