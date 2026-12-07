package com.evergarden.evergardenbackend.auth.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

/** {@code GOOGLE_CLIENT_ID} 한 줄이 클라이언트 ID 목록으로 바뀌는지(ADR-077) — 실제 설정 바인딩 그대로 확인한다. */
class GoogleOAuthPropertiesTest {

    private static GoogleOAuthProperties bind(String clientIds) {
        var source = new MapConfigurationPropertySource(Map.of(
                "oauth.google.token-info-uri", "https://oauth2.googleapis.com/tokeninfo",
                "oauth.google.client-ids", clientIds));
        return new Binder(source).bind("oauth.google", GoogleOAuthProperties.class).get();
    }

    @Test
    @DisplayName("ID 하나만 적어도 그대로 쓴다 — 기존 운영 값과 호환")
    void 하나() {
        GoogleOAuthProperties properties = bind("ios-id");

        assertThat(properties.clientIds()).containsExactly("ios-id");
        assertThat(properties.isOurClient("ios-id")).isTrue();
    }

    @Test
    @DisplayName("쉼표로 이으면 여러 개 — 앞뒤 공백 · 빈 칸은 버린다")
    void 여러_개() {
        GoogleOAuthProperties properties = bind(" ios-id , android-id ,");

        assertThat(properties.clientIds()).containsExactly("ios-id", "android-id");
        assertThat(properties.isOurClient("android-id")).isTrue();
        assertThat(properties.isOurClient("other-id")).isFalse();
        assertThat(properties.isOurClient(null)).isFalse();
    }

    @Test
    @DisplayName("비어 있으면 기동 실패 — 구글 로그인이 조용히 전부 막히는 것보다 낫다")
    void 비어_있음() {
        assertThatThrownBy(() -> bind(" , "))
                .isInstanceOf(BindException.class)
                .hasRootCauseInstanceOf(IllegalStateException.class);
    }
}
