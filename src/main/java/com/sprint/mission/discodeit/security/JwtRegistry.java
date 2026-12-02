package com.sprint.mission.discodeit.security;

import java.time.Instant;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

@Component
public class JwtRegistry {

    private record Entry(UUID userId, Instant expiresAt) {

    }

    // jti -> (userId, 만료시각)
    private final Map<String, Entry> activeRefreshTokens = new ConcurrentHashMap<>();

    // 리프레시 토큰 등록 (로그인 / 재발급 시)
    public void register(String jti, UUID userId, Instant expiresAt) {
        removeExpired();
        activeRefreshTokens.put(jti, new Entry(userId, expiresAt));
    }

    // 사용 처리: 등록돼 있었으면 true, 이미 사용됐거나 없으면 false
    // remove()는 원자적이라 같은 토큰으로 동시에 두 번 요청해도 한 번만 성공
    public boolean consume(String jti) {
        Entry entry = activeRefreshTokens.remove(jti);
        return entry != null && entry.expiresAt().isAfter(Instant.now());
    }

    // 사용자의 모든 리프레시 토큰 폐기 (재사용 감지, 권한 변경, 로그아웃 시)
    public void invalidateByUserId(UUID userId) {
        activeRefreshTokens.values().removeIf(entry -> entry.userId().equals(userId));
    }

    private void removeExpired() {
        Instant now = Instant.now();
        Iterator<Map.Entry<String, Entry>> it = activeRefreshTokens.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getValue().expiresAt().isBefore(now)) {
                it.remove();
            }
        }
    }
}