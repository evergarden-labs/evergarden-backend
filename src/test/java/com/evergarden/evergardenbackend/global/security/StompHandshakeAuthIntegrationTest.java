package com.evergarden.evergardenbackend.global.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evergarden.evergardenbackend.support.IntegrationTest;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * 공동 편집 WebSocket의 인증 위치(ADR-051 · docs/realtime-editing.md 2.2절).
 *
 * <p>앱은 토큰을 HTTP 핸드셰이크가 아니라 STOMP CONNECT 프레임에만 싣는다. 핸드셰이크를
 * 인증 필요로 막아 두면 운영에서 연결 자체가 401이 된다 — 테스트 프로필은 dev-auth가 꺼져
 * 있어 운영과 같은 조건에서 확인된다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class StompHandshakeAuthIntegrationTest extends IntegrationTest {

    @LocalServerPort
    int port;

    @Autowired JwtTokenProvider tokenProvider;
    @Autowired UserRepository userRepository;

    private StompSession connect(StompHeaders connectHeaders) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        return client.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connectHeaders,
                        new StompSessionHandlerAdapter() {})
                .get(5, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("핸드셰이크에 토큰이 없어도 CONNECT 프레임에 토큰이 있으면 연결된다")
    void CONNECT_프레임_토큰으로_연결() throws Exception {
        User user = userRepository.save(User.builder().nickname("핸드셰이크테스터").build());
        StompHeaders headers = new StompHeaders();
        headers.add("Authorization", "Bearer " + tokenProvider.issueAccessToken(user.getId(), Role.USER));

        StompSession session = connect(headers);
        try {
            assertThat(session.isConnected()).isTrue();
        } finally {
            session.disconnect();
        }
    }

    @Test
    @DisplayName("CONNECT 프레임에 토큰이 없으면 연결되지 않는다")
    void 토큰_없으면_연결_거부() {
        assertThatThrownBy(() -> connect(new StompHeaders())).isInstanceOf(Exception.class);
    }
}
