package com.ruoyi.framework.web.service;

import org.springframework.stereotype.Service;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** One-use verification codes and per-source / per-account limits. */
@Service
public class LoginChallengeService {
    private static final long CAPTCHA_SECONDS = 5 * 60;
    private static final int CLEANUP_THRESHOLD = 1_000;
    private static final String CAPTCHA_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CAPTCHA_LENGTH = 4;
    private static final DefaultRedisScript<String> CONSUME = new DefaultRedisScript<>(
            "local v=redis.call('get',KEYS[1]); redis.call('del',KEYS[1]); return v",String.class);
    private static final DefaultRedisScript<Long> COUNT = new DefaultRedisScript<>(
            "local n=redis.call('incr',KEYS[1]); if n==1 then redis.call('expire',KEYS[1],60) end; return n",Long.class);
    private final StringRedisTemplate redis;

    public LoginChallengeService() { this.redis = null; }

    @Autowired
    public LoginChallengeService(@Value("${token.store}") String store, StringRedisTemplate redis) {
        this.redis = "redis".equals(store) ? redis : null;
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Captcha> captchas = new ConcurrentHashMap<>();

    private final Map<String, Window> attempts = new ConcurrentHashMap<>();

    public synchronized void limit(String key, int maximum) {
        if (redis != null) {
            Long count = redis.execute(COUNT, List.of("wuye:limit:" + key));
            if (count == null || count > maximum) throw new Busy();
            return;
        }
        long now = Instant.now().getEpochSecond();
        if (attempts.size() >= 4096) {
            attempts.values().removeIf(window -> window.until <= now);
            if (attempts.size() >= 4096 && !attempts.containsKey(key)) throw new Busy();
        }
        Window window = attempts.get(key);
        if (window == null || window.until <= now) window = new Window(0, now + 60);
        if (window.count >= maximum) throw new Busy();
        attempts.put(key, new Window(window.count + 1, window.until));
    }

    public static final class Busy extends RuntimeException {}
    private record Window(int count, long until) {}

    public void verifyCaptcha(String id, String code) {
        if (redis != null) {
            if (!id.matches("[A-Za-z0-9_-]{16}") || !code.equalsIgnoreCase(redis.execute(CONSUME, List.of("wuye:captcha:" + id)))) {
                throw new IllegalArgumentException("验证码错误或已过期，请刷新后重试");
            }
            return;
        }
        Captcha captcha = captchas.remove(id);
        if (captcha == null || captcha.expires() <= Instant.now().getEpochSecond()
                || !captcha.code().equalsIgnoreCase(code)) {
            throw new IllegalArgumentException("验证码错误或已过期，请刷新后重试");
        }
    }

    public synchronized CaptchaChallenge newCaptcha() {
        long now = Instant.now().getEpochSecond();
        if (captchas.size() > CLEANUP_THRESHOLD) {
            captchas.values().removeIf(captcha -> captcha.expires() <= now);
            if (captchas.size() >= 4096) throw new Busy();
        }
        StringBuilder code = new StringBuilder(CAPTCHA_LENGTH);
        for (int index = 0; index < CAPTCHA_LENGTH; index++) {
            code.append(CAPTCHA_ALPHABET.charAt(random.nextInt(CAPTCHA_ALPHABET.length())));
        }
        String id = randomId(12);
        if (redis == null) captchas.put(id, new Captcha(code.toString(), now + CAPTCHA_SECONDS));
        else redis.opsForValue().set("wuye:captcha:" + id, code.toString(), Duration.ofSeconds(CAPTCHA_SECONDS));
        StringBuilder svg = new StringBuilder("<svg xmlns='http://www.w3.org/2000/svg' width='112' height='38' viewBox='0 0 112 38'>");
        svg.append("<rect width='112' height='38' rx='3' fill='#f3f7e8'/>");
        for (int i = 0; i < 5; i++) {
            svg.append("<line x1='").append(random.nextInt(112)).append("' y1='").append(random.nextInt(38))
                    .append("' x2='").append(random.nextInt(112)).append("' y2='").append(random.nextInt(38))
                    .append("' stroke='#a6b694' stroke-width='1'/>");
        }
        for (int i = 0; i < code.length(); i++) {
            svg.append("<text x='").append(13 + i * 24).append("' y='26' font-family='serif' font-size='23' font-weight='bold' fill='#50603e' transform='rotate(")
                    .append(random.nextInt(25) - 12).append(' ').append(13 + i * 24).append(" 20)'>")
                    .append(code.charAt(i)).append("</text>");
        }
        svg.append("</svg>");
        return new CaptchaChallenge(id, svg.toString());
    }

    private String randomId(int byteCount) {
        byte[] bytes = new byte[byteCount];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public record CaptchaChallenge(String id, String svg) {}
    private record Captcha(String code, long expires) {}
}
