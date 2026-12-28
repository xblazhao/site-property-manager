package com.ruoyi.framework.web.service;

import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.framework.web.service.SessionStore.Ticket;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** RuoYi JWT + session lookup, adapted for HttpOnly cookies and revocable property accounts. */
@Component
public class TokenService {
    public static final String COOKIE = "wuye_ry_session";
    private static final Duration MAX_AGE = Duration.ofHours(8);
    private final SecretKey signingKey;
    private final SessionStore sessions;
    private final Principals principals;

    public interface Principals {
        LoginUser load(Ticket ticket);
    }

    public TokenService(SessionStore sessions, Principals principals, @Value("${token.secret:}") String secret) {
        this.sessions = sessions;
        this.principals = principals;
        if (secret.isBlank() && sessions instanceof SessionStore.Redis) {
            throw new IllegalStateException("Redis 模式需配置 RUOYI_TOKEN_SECRET");
        }
        // A new local key on every start preserves the previous restart/logout behaviour.
        this.signingKey = secret.isBlank() ? Jwts.SIG.HS512.key().build()
                : Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        if (signingKey.getEncoded().length < 64) throw new IllegalStateException("令牌签名密钥至少需要 64 字节");
    }

    public String createToken(String accountId, String version) {
        String token = UUID.randomUUID().toString();
        long expires = System.currentTimeMillis() + MAX_AGE.toMillis();
        String jwt = Jwts.builder().claim(Constants.LOGIN_USER_KEY, token)
                .expiration(new Date(expires)).signWith(signingKey, Jwts.SIG.HS512).compact();
        sessions.put(getTokenKey(token), new Ticket(accountId, version, expires));
        return jwt;
    }

    public LoginUser getLoginUser(HttpServletRequest request) {
        String jwt = getToken(request);
        if (jwt == null || jwt.isBlank()) return null;
        String token;
        try {
            token = Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(jwt)
                    .getPayload().get(Constants.LOGIN_USER_KEY, String.class);
        } catch (JwtException | IllegalArgumentException e) {
            return null;
        }
        if (token == null || token.isBlank()) return null;
        Ticket ticket = sessions.touch(getTokenKey(token));
        if (ticket == null) return null;
        try {
            LoginUser user = principals.load(ticket);
            user.setToken(token);
            user.setExpireTime(ticket.expiresAt());
            return user;
        } catch (SecurityException revoked) {
            delLoginUser(token);
            return null;
        }
    }

    public void delLoginUser(String token) {
        if (token != null) sessions.delete(getTokenKey(token));
    }

    private String getToken(HttpServletRequest request) {
        if (request.getCookies() != null) {
            for (Cookie cookie : request.getCookies()) {
                if (COOKIE.equals(cookie.getName())) return cookie.getValue();
            }
        }
        return null;
    }

    private String getTokenKey(String uuid) {
        return "wuye:" + CacheConstants.LOGIN_TOKEN_KEY + uuid;
    }
}
