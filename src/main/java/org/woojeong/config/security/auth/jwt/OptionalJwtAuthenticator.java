package org.woojeong.config.security.auth.jwt;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.woojeong.config.security.auth.jwt.extractor.JwtHeaderTokenExtractor;
import org.woojeong.config.security.auth.jwt.model.RawAccessJwtToken;
import org.woojeong.config.security.user.WjUserInfo;

import java.util.Optional;

/**
 * 공개 API(/api/v1/public/**)에서 Authorization 헤더가 있으면 검증한다.
 * 헤더가 없거나 토큰이 틀리거나 만료됐으면 비로그인으로 본다(공개 응답은 그대로 둔다).
 */
@Component
public class OptionalJwtAuthenticator {

    private static final Logger logger = LoggerFactory.getLogger(OptionalJwtAuthenticator.class);

    private final JwtAuthProvider jwtAuthProvider;

    @Autowired
    public OptionalJwtAuthenticator(JwtSettings jwtSettings) {
        this.jwtAuthProvider = new JwtAuthProvider(jwtSettings);
    }

    public Optional<WjUserInfo> authenticate(String authorizationHeader) {
        if (authorizationHeader == null
                || !authorizationHeader.startsWith(JwtHeaderTokenExtractor.HEADER_PREFIX)
                || authorizationHeader.length() <= JwtHeaderTokenExtractor.HEADER_PREFIX.length()) {
            return Optional.empty();
        }
        String token = authorizationHeader.substring(JwtHeaderTokenExtractor.HEADER_PREFIX.length()).trim();
        try {
            Object principal = jwtAuthProvider
                    .authenticate(new JwtAuthToken(new RawAccessJwtToken(token)))
                    .getPrincipal();
            if (principal instanceof WjUserInfo && ((WjUserInfo) principal).getUser_idx() != null) {
                return Optional.of((WjUserInfo) principal);
            }
        } catch (RuntimeException e) {
            // 잘못된 서명·만료·필수 claim 누락(리프레시 토큰 등)은 모두 비로그인으로 처리
            logger.debug("공개 API 토큰 검증 실패: {}", e.getMessage());
        }
        return Optional.empty();
    }
}
