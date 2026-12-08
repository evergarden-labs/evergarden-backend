package com.evergarden.evergardenbackend.auth.service;

import com.evergarden.evergardenbackend.archive.entity.ArchiveCollaborator;
import com.evergarden.evergardenbackend.archive.entity.CollaborationStatus;
import com.evergarden.evergardenbackend.archive.entity.CollaboratorStatus;
import com.evergarden.evergardenbackend.archive.repository.ArchiveCollaboratorRepository;
import com.evergarden.evergardenbackend.archive.service.ArchiveCollaborationService;
import com.evergarden.evergardenbackend.auth.client.SocialAuthClient;
import com.evergarden.evergardenbackend.auth.dto.AuthResult;
import com.evergarden.evergardenbackend.auth.dto.TokenPair;
import com.evergarden.evergardenbackend.auth.entity.SocialAccount;
import com.evergarden.evergardenbackend.auth.entity.SocialProvider;
import com.evergarden.evergardenbackend.auth.repository.SocialAccountRepository;
import com.evergarden.evergardenbackend.global.exception.BusinessException;
import com.evergarden.evergardenbackend.global.exception.ErrorCode;
import com.evergarden.evergardenbackend.global.security.IssuedRefreshToken;
import com.evergarden.evergardenbackend.global.security.JwtTokenProvider;
import com.evergarden.evergardenbackend.global.security.RefreshTokenPrincipal;
import com.evergarden.evergardenbackend.global.security.RefreshTokenStore;
import com.evergarden.evergardenbackend.global.security.Role;
import com.evergarden.evergardenbackend.report.entity.Sanction;
import com.evergarden.evergardenbackend.report.entity.SanctionType;
import com.evergarden.evergardenbackend.report.repository.SanctionRepository;
import com.evergarden.evergardenbackend.user.entity.User;
import com.evergarden.evergardenbackend.user.entity.UserStatus;
import com.evergarden.evergardenbackend.user.repository.UserRepository;
import com.evergarden.evergardenbackend.user.service.NicknameGenerator;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 인증(AUTH-01~07) — 소셜 로그인·가입·복구·재발급·로그아웃·탈퇴. */
@Service
@Transactional
public class AuthService {

    /** 닉네임 유니크 제약 경합 시 재시도 횟수(ADR-006). 연속으로 겹칠 확률은 극히 낮다. */
    private static final int MAX_NICKNAME_RETRIES = 5;

    private final SocialAccountRepository socialAccountRepository;
    private final UserRepository userRepository;
    private final SanctionRepository sanctionRepository;
    private final ArchiveCollaboratorRepository archiveCollaboratorRepository;
    private final ArchiveCollaborationService archiveCollaborationService;
    private final JwtTokenProvider tokenProvider;
    private final RefreshTokenStore refreshTokenStore;
    private final NicknameGenerator nicknameGenerator;
    private final List<SocialAuthClient> socialAuthClients;
    private final WithdrawalDataPurger withdrawalDataPurger;
    private final int restoreGraceDays;

    public AuthService(
            SocialAccountRepository socialAccountRepository,
            UserRepository userRepository,
            SanctionRepository sanctionRepository,
            ArchiveCollaboratorRepository archiveCollaboratorRepository,
            ArchiveCollaborationService archiveCollaborationService,
            JwtTokenProvider tokenProvider,
            RefreshTokenStore refreshTokenStore,
            NicknameGenerator nicknameGenerator,
            List<SocialAuthClient> socialAuthClients,
            WithdrawalDataPurger withdrawalDataPurger,
            @Value("${policy.withdrawal.restore-grace-days}") int restoreGraceDays) {
        this.socialAccountRepository = socialAccountRepository;
        this.userRepository = userRepository;
        this.sanctionRepository = sanctionRepository;
        this.archiveCollaboratorRepository = archiveCollaboratorRepository;
        this.archiveCollaborationService = archiveCollaborationService;
        this.tokenProvider = tokenProvider;
        this.refreshTokenStore = refreshTokenStore;
        this.nicknameGenerator = nicknameGenerator;
        this.socialAuthClients = socialAuthClients;
        this.withdrawalDataPurger = withdrawalDataPurger;
        this.restoreGraceDays = restoreGraceDays;
    }

    /** 소셜 로그인·회원가입(AUTH-01·02). 차단·탈퇴 회원은 여기서 막는다(AUTH-06). */
    public AuthResult loginWithSocial(String providerRaw, String socialAccessToken) {
        SocialProvider provider = SocialProvider.from(providerRaw);
        String providerUserId = clientFor(provider).verify(socialAccessToken);

        var existing = socialAccountRepository.findByProviderAndProviderUserId(provider, providerUserId);
        boolean isNewUser = existing.isEmpty();
        User user;
        if (isNewUser) {
            user = registerNewUser(provider, providerUserId);
        } else {
            user = existing.get().getUser();
            checkLoginable(user);
        }
        return issueAuthResult(user, isNewUser);
    }

    /**
     * 탈퇴한 계정을 복구한다(AUTH-07). 로그인이 막혀 있어 액세스 토큰을 못 쓰므로,
     * 탈퇴할 때 연결돼 있던 소셜 계정의 토큰으로 본인을 확인한다(ADR-054).
     */
    public AuthResult restoreAccount(String providerRaw, String socialAccessToken) {
        SocialProvider provider = SocialProvider.from(providerRaw);
        String providerUserId = clientFor(provider).verify(socialAccessToken);

        SocialAccount account = socialAccountRepository.findByProviderAndProviderUserId(provider, providerUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        User user = account.getUser();

        if (user.getStatus() != UserStatus.WITHDRAWN) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST);
        }
        if (!user.isRestorableAt(LocalDateTime.now(), restoreGraceDays)) {
            throw new BusinessException(ErrorCode.RESTORE_PERIOD_EXPIRED);
        }
        user.restore();
        return issueAuthResult(user, false);
    }

    /**
     * 액세스 토큰 재발급(AUTH-05). 리프레시 토큰도 함께 회전한다(ADR-055).
     *
     * <p>{@code Authorization} 헤더가 아니라 요청 본문으로 토큰이 들어와 {@code JwtAuthenticationFilter}를
     * 거치지 않는다 — 서명·형식 오류를 여기서 직접 잡아야 한다.
     */
    public TokenPair refreshToken(String refreshToken) {
        RefreshTokenPrincipal parsed = parseRefreshTokenOrThrow(refreshToken);
        if (!refreshTokenStore.isValid(parsed.userId(), parsed.jti())) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        }
        String accessToken = tokenProvider.issueAccessToken(parsed.userId(), parsed.role());
        IssuedRefreshToken newRefresh = tokenProvider.issueRefreshToken(parsed.userId(), parsed.role());
        refreshTokenStore.save(parsed.userId(), newRefresh.jti());
        return new TokenPair(accessToken, newRefresh.token());
    }

    /** 로그아웃(AUTH-03). 지금 유효한 리프레시 토큰을 폐기한다. */
    public void logout(Long userId) {
        refreshTokenStore.revoke(userId);
    }

    /**
     * 회원 탈퇴(AUTH-04). 상태 전환·토큰 폐기·공동 편집 정리까지 한다(ADR-054).
     * 남긴 기록은 30일 유예가 끝나면 {@link #anonymizeExpiredWithdrawals}가 지운다(ADR-079).
     */
    public void withdraw(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        user.withdraw(LocalDateTime.now());
        refreshTokenStore.revoke(userId);
        endArchiveParticipation(userId);
    }

    /**
     * 복구 유예가 끝난 탈퇴 회원을 익명화하고, 남긴 기록을 지운다(ADR-054 · ADR-079). 소셜 계정 연결을 끊어야
     * {@link #loginWithSocial}이 그 소셜 계정을 "처음 보는 계정"으로 다시 받아들인다 —
     * 끊지 않으면 {@link #checkLoginable}이 영원히 {@code USER_WITHDRAWN}을 던져
     * 같은 소셜 계정으로는 다시 가입할 길이 없어진다.
     */
    public int anonymizeExpiredWithdrawals(LocalDateTime now) {
        LocalDateTime cutoff = now.minusDays(restoreGraceDays);
        List<User> expired = userRepository.findByStatusAndWithdrawnAtLessThanEqual(UserStatus.WITHDRAWN, cutoff);
        for (User user : expired) {
            socialAccountRepository.deleteByUser_Id(user.getId());
            withdrawalDataPurger.purge(user.getId());
            user.anonymize();
        }
        return expired.size();
    }

    /**
     * 탈퇴 시 공동 편집을 정리한다(ADR-054). 소유한 아카이브 중 공동 편집이 열려 있으면
     * 종료하고(참여자에게 실시간 알림이 간다 — {@link ArchiveCollaborationService#close}가
     * 이미 발행하는 이벤트), 참여 중이던 아카이브에서는 나간 것으로 처리한다.
     *
     * <p>초대만 받고 아직 수락하지 않은 것(INVITED)은 ADR-054에 명시가 없어 손대지 않는다.
     */
    private void endArchiveParticipation(Long userId) {
        List<ArchiveCollaborator> joined =
                archiveCollaboratorRepository.findByUser_IdAndStatus(userId, CollaboratorStatus.JOINED);
        for (ArchiveCollaborator collaborator : joined) {
            Long archiveId = collaborator.getArchive().getId();
            if (collaborator.isOwner()) {
                if (collaborator.getArchive().getCollaborationStatus() == CollaborationStatus.OPEN) {
                    archiveCollaborationService.close(userId, archiveId);
                }
            } else {
                archiveCollaborationService.leave(userId, archiveId);
            }
        }
    }

    /**
     * {@code provider()}를 매 호출마다 다시 확인한다 — 생성자에서 미리 {@code Map}으로
     * 굳혀두면, 그 시점에 아직 스텁되지 않은 목(mock) 빈이 {@code provider()}로 {@code null}을
     * 돌려줘 컨텍스트 기동 자체가 실패한다(테스트에서 {@code @MockitoBean}으로 클라이언트를
     * 갈아 끼울 때 실제로 겪은 문제).
     */
    /**
     * {@code JwtAuthenticationFilter.authenticate()}와 같은 분기다 — 액세스 토큰은 필터가
     * 이렇게 잡아주지만, 리프레시 토큰은 본문으로 오가서 여기서 직접 잡아야 한다.
     */
    private RefreshTokenPrincipal parseRefreshTokenOrThrow(String refreshToken) {
        try {
            return tokenProvider.parseRefreshToken(refreshToken);
        } catch (ExpiredJwtException e) {
            throw new BusinessException(ErrorCode.REFRESH_TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.TOKEN_INVALID);
        }
    }

    private SocialAuthClient clientFor(SocialProvider provider) {
        return socialAuthClients.stream()
                .filter(client -> client.provider() == provider)
                .findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_REQUEST));
    }

    /**
     * 신규 회원을 만든다. 두 유니크 제약(닉네임, {@code (provider, providerUserId)}) 모두
     * 경합에 대비한다(ADR-006). 닉네임은 그 자리에서 새 값으로 다시 시도하면 되지만,
     * 소셜 계정 연결은 재시도해도 소용없다 — 같은 소셜 계정이라 다른 값을 시도할 수 없다.
     * 그 경우는 예외를 {@link BusinessException}으로 바꿔 트랜잭션 전체를 롤백시킨다 —
     * 이미 저장된 {@code User}도 함께 사라져 고아 행이 남지 않는다.
     */
    private User registerNewUser(SocialProvider provider, String providerUserId) {
        User user = saveUserWithUniqueNickname();

        SocialAccount account = SocialAccount.builder()
                .user(user).provider(provider).providerUserId(providerUserId).build();
        try {
            socialAccountRepository.saveAndFlush(account);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.SOCIAL_ACCOUNT_ALREADY_LINKED);
        }
        return user;
    }

    /**
     * {@code NicknameGenerator}가 저장 전에 미리 중복을 확인해도, 그 사이 다른 요청이
     * 같은 값을 먼저 저장하면 유니크 제약(ADR-025)에 걸린다 — 확인과 저장 사이의
     * 경합이라 미리 보는 것만으론 못 막는다(ADR-006). 저장 자체를 재시도해서 막는다.
     */
    private User saveUserWithUniqueNickname() {
        for (int attempt = 0; attempt < MAX_NICKNAME_RETRIES; attempt++) {
            User user = User.builder().nickname(nicknameGenerator.generate()).build();
            try {
                return userRepository.saveAndFlush(user);
            } catch (DataIntegrityViolationException e) {
                // 경합 — 다른 닉네임으로 다시 시도한다
            }
        }
        throw new BusinessException(ErrorCode.INTERNAL_ERROR);
    }

    private void checkLoginable(User user) {
        if (user.getStatus() == UserStatus.BLOCKED) {
            throw blockedException(user);
        }
        if (user.getStatus() == UserStatus.WITHDRAWN) {
            throw withdrawnException(user);
        }
    }

    /** 차단 사유·시점을 안내한다(AUTH-06). 제재 이력이 없으면(이론상 있을 수 없음) 값 없이 내려간다. */
    private BusinessException blockedException(User user) {
        Sanction latestBlock = sanctionRepository
                .findTopByUser_IdAndTypeOrderByCreatedAtDesc(user.getId(), SanctionType.BLOCK)
                .orElse(null);
        Map<String, Object> details = new HashMap<>();
        details.put("reason", latestBlock != null ? latestBlock.getReason() : null);
        details.put("blockedAt", latestBlock != null ? latestBlock.getCreatedAt().toString() : null);
        return new BusinessException(ErrorCode.USER_BLOCKED, details);
    }

    /** {@code JwtAuthenticationFilter.withdrawn()}과 같은 계산이다(ADR-054) — 로그인 시점 전용이라 따로 둔다. */
    private BusinessException withdrawnException(User user) {
        LocalDateTime withdrawnAt = user.getWithdrawnAt();
        if (withdrawnAt == null) {
            return new BusinessException(ErrorCode.USER_WITHDRAWN);
        }
        LocalDateTime restorableUntil = withdrawnAt.plusDays(restoreGraceDays);
        if (LocalDateTime.now().isAfter(restorableUntil)) {
            return new BusinessException(ErrorCode.USER_WITHDRAWN);
        }
        return new BusinessException(ErrorCode.USER_WITHDRAWN,
                Map.of("restorableUntil", restorableUntil.toString()));
    }

    private AuthResult issueAuthResult(User user, boolean isNewUser) {
        TokenPair tokens = issueTokens(user);
        return new AuthResult(tokens.accessToken(), tokens.refreshToken(), isNewUser, user.isOnboardingCompleted());
    }

    private TokenPair issueTokens(User user) {
        String accessToken = tokenProvider.issueAccessToken(user.getId(), Role.USER);
        IssuedRefreshToken refresh = tokenProvider.issueRefreshToken(user.getId(), Role.USER);
        refreshTokenStore.save(user.getId(), refresh.jti());
        return new TokenPair(accessToken, refresh.token());
    }
}
