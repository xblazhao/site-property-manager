package com.property.wuye.controller;

import com.property.wuye.service.BusinessService.Identity;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Stores expiring HTTP sessions and single-use captcha challenges for this process. */
final class SessionManager {
    private static final long SESSION_SECONDS = 8 * 60 * 60;
    private static final long CAPTCHA_SECONDS = 5 * 60;
    private static final int CLEANUP_THRESHOLD = 1_000;
    private static final String CAPTCHA_ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int CAPTCHA_LENGTH = 4;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Captcha> captchas = new ConcurrentHashMap<>();

    private final Map<String, Window> attempts = new ConcurrentHashMap<>();
    private static final long IDLE_SECONDS = 30 * 60;

    synchronized void limit(String key, int maximum) {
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

    static final class Busy extends RuntimeException {}
    private record Window(int count, long until) {}

    synchronized String issue(Identity identity) {
        long now = Instant.now().getEpochSecond();
        if (sessions.size() >= CLEANUP_THRESHOLD) {
            sessions.values().removeIf(session -> session.expired(now));
            if (sessions.size() >= 10000) throw new Busy();
        }
        String token = randomId(32);
        sessions.put(token, new Session(identity, now + SESSION_SECONDS, now + IDLE_SECONDS));
        return token;
    }

    Identity identity(String token) {
        long now = Instant.now().getEpochSecond();
        Session current = sessions.computeIfPresent(token, (key, old) ->
                old.expired(now) ? null : new Session(old.identity, old.expires, now + IDLE_SECONDS));
        if (current == null) throw new SecurityException("未登录或会话已过期");
        return current.identity;
    }

    void revoke(String token) {
        sessions.remove(token);
    }

    void verifyCaptcha(String id, String code) {
        Captcha captcha = captchas.remove(id);
        if (captcha == null || captcha.expires() <= Instant.now().getEpochSecond()
                || !captcha.code().equalsIgnoreCase(code)) {
            throw new IllegalArgumentException("验证码错误或已过期，请刷新后重试");
        }
    }

    synchronized CaptchaChallenge newCaptcha() {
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
        captchas.put(id, new Captcha(code.toString(), now + CAPTCHA_SECONDS));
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

    record CaptchaChallenge(String id, String svg) {}
    private record Session(Identity identity, long expires, long idleUntil) {
        boolean expired(long time) { return expires <= time || idleUntil <= time; }
    }
    private record Captcha(String code, long expires) {}
}
