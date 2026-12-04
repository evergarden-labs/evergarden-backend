package com.evergarden.evergardenbackend.auth.repository;

import com.evergarden.evergardenbackend.auth.entity.SocialAccount;
import com.evergarden.evergardenbackend.auth.entity.SocialProvider;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SocialAccountRepository extends JpaRepository<SocialAccount, Long> {

    Optional<SocialAccount> findByProviderAndProviderUserId(SocialProvider provider, String providerUserId);

    /** 관리자 회원 상세의 {@code socialProviders}(ADMIN-13). */
    List<SocialAccount> findByUser_Id(Long userId);

    /** 복구 유예가 끝나면 연결을 끊어 같은 소셜 계정으로 재가입할 수 있게 한다(ADR-054). */
    void deleteByUser_Id(Long userId);
}
