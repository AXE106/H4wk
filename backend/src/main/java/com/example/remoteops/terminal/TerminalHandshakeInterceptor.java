package com.example.remoteops.terminal;

import com.example.remoteops.auth.JwtTokenProvider;
import com.example.remoteops.auth.TokenBlacklist;
import com.example.remoteops.auth.UserDetailsServiceImpl;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import java.net.URI;
import java.util.Map;

/** 拒绝无有效 JWT 或缺少 ssh:connect 权限的终端 WebSocket 握手。 */
@Component
public class TerminalHandshakeInterceptor implements HandshakeInterceptor {

    private final JwtTokenProvider jwtTokenProvider;
    private final TokenBlacklist tokenBlacklist;
    private final UserDetailsServiceImpl userDetailsService;

    public TerminalHandshakeInterceptor(JwtTokenProvider jwtTokenProvider,
                                        TokenBlacklist tokenBlacklist,
                                        UserDetailsServiceImpl userDetailsService) {
        this.jwtTokenProvider = jwtTokenProvider;
        this.tokenBlacklist = tokenBlacklist;
        this.userDetailsService = userDetailsService;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        URI uri = request.getURI();
        String query = uri.getQuery();
        if (query == null) {
            return false;
        }
        String token = null;
        for (String pair : query.split("&")) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2 && parts[0].equals("token")) {
                token = java.net.URLDecoder.decode(parts[1], java.nio.charset.StandardCharsets.UTF_8);
            }
        }
        if (token == null || tokenBlacklist.isRevoked(token) || !jwtTokenProvider.isValid(token)) {
            return false;
        }
        String username = jwtTokenProvider.parseUsername(token);
        // 权限从数据库实时加载，与 HTTP 接口保持一致，杜绝绕开 @PreAuthorize 的连接
        UserDetails user;
        try {
            user = userDetailsService.loadUserByUsername(username);
        } catch (Exception ex) {
            return false;
        }
        boolean canConnect = user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ssh:connect"::equals);
        if (!canConnect) {
            return false;
        }
        attributes.put("username", username);
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // no-op
    }
}
