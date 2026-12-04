package com.example.remoteops.auth;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登出后的 Token 吊销列表。
 *
 * 采用内存黑名单，键为 Token 本身，值为其过期时间。
 * 无需改动数据库结构；过期项在校验时惰性清理，避免无限增长。
 * 单实例部署下即时生效；多实例部署需改用共享缓存（如 Redis）。
 */
@Component
public class TokenBlacklist {

    private final Map<String, Instant> revoked = new ConcurrentHashMap<>();

    public void revoke(String token, Instant expiresAt) {
        if (token == null || token.isBlank() || expiresAt == null) return;
        if (expiresAt.isAfter(Instant.now())) {
            revoked.put(token, expiresAt);
        }
    }

    public boolean isRevoked(String token) {
        if (token == null || token.isBlank()) return false;
        Instant expiresAt = revoked.get(token);
        if (expiresAt == null) return false;
        if (expiresAt.isBefore(Instant.now())) {
            revoked.remove(token);
            return false;
        }
        return true;
    }
}
