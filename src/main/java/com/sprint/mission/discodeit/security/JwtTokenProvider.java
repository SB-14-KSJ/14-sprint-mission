package com.sprint.mission.discodeit.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JwtTokenProvider {

    public static final String ACCESS = "access";
    public static final String REFRESH = "refresh";

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TYPE = "type";

    private final long accessTokenValiditySeconds;
    private final long refreshTokenValiditySeconds;
    private final JWSSigner signer;
    private final JWSVerifier verifier;
    private final DiscodeitUserDetailsService userDetailsService;

    public JwtTokenProvider(
        @Value("${discodeit.jwt.secret}") String secret,
        @Value("${discodeit.jwt.access-token-validity-seconds}") long accessTokenValiditySeconds,
        @Value("${discodeit.jwt.refresh-token-validity-seconds}") long refreshTokenValiditySeconds,
        DiscodeitUserDetailsService userDetailsService
    ) throws JOSEException {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) {
            throw new IllegalArgumentException("JWT secret은 32바이트 이상이어야 합니다.");
        }
        this.signer = new MACSigner(key);
        this.verifier = new MACVerifier(key);
        this.accessTokenValiditySeconds = accessTokenValiditySeconds;
        this.refreshTokenValiditySeconds = refreshTokenValiditySeconds;
        this.userDetailsService = userDetailsService;
    }

    // 액세스 토큰 발급
    public String generateAccessToken(DiscodeitUserDetails userDetails) {
        return generateToken(userDetails, ACCESS, accessTokenValiditySeconds);
    }

    // 리프레시 토큰 발급
    public String generateRefreshToken(DiscodeitUserDetails userDetails) {
        return generateToken(userDetails, REFRESH, refreshTokenValiditySeconds);
    }

    // 공통 토큰 생성: 클레임 구성 -> HS256 서명 -> 문자열 직렬화
    private String generateToken(DiscodeitUserDetails userDetails, String type, long validitySeconds) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(validitySeconds);

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
            .subject(userDetails.getUsername())
            .jwtID(UUID.randomUUID().toString())
            .issueTime(Date.from(now))
            .expirationTime(Date.from(expiry))
            .claim(CLAIM_USER_ID, userDetails.getUserDto().id().toString())
            .claim(CLAIM_ROLE, userDetails.getUserDto().role().name())
            .claim(CLAIM_TYPE, type)
            .build();

        try {
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(signer);
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT 서명에 실패했습니다.", e);
        }
    }

    // 유효성 검사: 서명 + 만료 + 토큰 타입
    public boolean validateToken(String token, String expectedType) {
        try {
            SignedJWT jwt = SignedJWT.parse(token);
            if (!jwt.verify(verifier)) {
                return false;
            }
            JWTClaimsSet claims = jwt.getJWTClaimsSet();
            Date expiration = claims.getExpirationTime();
            if (expiration == null || expiration.before(new Date())) {
                return false;
            }
            return expectedType.equals(claims.getStringClaim(CLAIM_TYPE));
        } catch (ParseException | JOSEException e) {
            log.debug("JWT 검증 실패: {}", e.getMessage());
            return false;
        }
    }

    // 토큰에서 username 추출
    public String getUsername(String token) {
        return getClaims(token).getSubject();
    }

    // 토큰에서 jti 추출 (나중에 토큰 무효화/블랙리스트에 사용)
    public String getTokenId(String token) {
        return getClaims(token).getJWTID();
    }

    // 리프레시 토큰으로 새 액세스 토큰 발급
    public String refreshAccessToken(String refreshToken) {
        if (!validateToken(refreshToken, REFRESH)) {
            throw new IllegalArgumentException("유효하지 않은 리프레시 토큰입니다.");
        }
        String username = getUsername(refreshToken);
        // 토큰의 role을 그대로 쓰지 않고 DB에서 다시 조회 -> 권한 변경 반영
        DiscodeitUserDetails userDetails =
            (DiscodeitUserDetails) userDetailsService.loadUserByUsername(username);
        return generateAccessToken(userDetails);
    }

    private JWTClaimsSet getClaims(String token) {
        try {
            return SignedJWT.parse(token).getJWTClaimsSet();
        } catch (ParseException e) {
            throw new IllegalArgumentException("JWT 파싱에 실패했습니다.", e);
        }
    }

    public long getRefreshTokenValiditySeconds() {
        return refreshTokenValiditySeconds;
    }

    public UUID getUserId(String token) {
        try {
            return UUID.fromString(getClaims(token).getStringClaim(CLAIM_USER_ID));
        } catch (ParseException e) {
            throw new IllegalArgumentException("JWT 파싱에 실패했습니다.", e);
        }
    }

    public Instant getExpiration(String token) {
        return getClaims(token).getExpirationTime().toInstant();
    }

}