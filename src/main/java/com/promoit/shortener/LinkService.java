package com.promoit.shortener;

import java.awt.Desktop;
import java.net.URI;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class LinkService {
    private static final String CODE_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppConfig config;
    private final LinkRepository repository;
    private final NotificationService notifications;
    private final Clock clock;

    public LinkService(AppConfig config, LinkRepository repository, NotificationService notifications, Clock clock) {
        this.config = config;
        this.repository = repository;
        this.notifications = notifications;
        this.clock = clock;
    }

    public ShortLink createShortLink(UUID userId, String originalUrl, Integer maxClicks, Long ttlMinutes) {
        String normalizedUrl = normalizeAndValidateUrl(originalUrl);
        int limit = maxClicks == null ? config.getDefaultMaxClicks() : maxClicks;
        if (limit <= 0) {
            throw new IllegalArgumentException("Лимит переходов должен быть больше 0.");
        }
        long minutes = ttlMinutes == null ? config.getDefaultTtl().toMinutes() : ttlMinutes;
        if (minutes <= 0) {
            throw new IllegalArgumentException("Время жизни должно быть больше 0 минут.");
        }

        Instant now = clock.instant();
        Instant expiresAt = now.plusSeconds(minutes * 60);
        return createUniqueLink(userId, normalizedUrl, now, expiresAt, limit);
    }

    public List<ShortLink> listUserLinks(UUID userId) {
        cleanupExpired();
        return repository.findByOwner(userId);
    }

    public Optional<ShortLink> findByCode(String code) {
        return repository.findByCode(normalizeCode(code));
    }

    public boolean deleteLink(UUID userId, String code) {
        return repository.delete(normalizeCode(code), userId);
    }

    public ShortLink updateLimit(UUID userId, String code, int newLimit) {
        if (newLimit <= 0) {
            throw new IllegalArgumentException("Лимит переходов должен быть больше 0.");
        }
        ShortLink link = getOwnedLink(userId, code);
        synchronized (link) {
            ensureNotExpired(link);
            link.setMaxClicks(newLimit);
            if (link.isLimitReached()) {
                link.deactivate("LIMIT_REACHED");
                notifyLimitReached(link);
            } else if (link.isActive()) {
                // remains active
            }
        }
        return link;
    }

    public String openLink(String codeInput) {
        cleanupExpired();
        String code = normalizeCode(codeInput);
        ShortLink link = repository.findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException("Ссылка не найдена: " + codeInput));

        synchronized (link) {
            Instant now = clock.instant();
            if (link.isExpired(now)) {
                link.deactivate("EXPIRED");
                notifyExpired(link);
                repository.delete(link.getCode(), link.getOwnerId());
                throw new IllegalStateException("Ссылка недоступна: срок жизни истек.");
            }
            if (!link.isActive() || link.isLimitReached()) {
                link.deactivate("LIMIT_REACHED");
                notifyLimitReached(link);
                throw new IllegalStateException("Ссылка недоступна: лимит переходов исчерпан.");
            }

            link.incrementClickCount();
            if (link.isLimitReached()) {
                link.deactivate("LIMIT_REACHED");
                notifyLimitReached(link);
            }

            String url = link.getOriginalUrl();
            browse(url);
            return url;
        }
    }

    public int cleanupExpired() {
        Instant now = clock.instant();
        int removed = 0;
        for (ShortLink link : repository.findAll()) {
            synchronized (link) {
                if (link.isExpired(now)) {
                    notifyExpired(link);
                    if (repository.delete(link.getCode(), link.getOwnerId())) {
                        removed++;
                    }
                }
            }
        }
        return removed;
    }

    public List<String> drainNotifications(UUID userId) {
        return notifications.drain(userId);
    }

    public String formatShortUrl(ShortLink link) {
        return config.getBaseUrl() + link.getCode();
    }

    public AppConfig getConfig() {
        return config;
    }

    private ShortLink getOwnedLink(UUID userId, String code) {
        ShortLink link = repository.findByCode(normalizeCode(code))
                .orElseThrow(() -> new IllegalArgumentException("Ссылка не найдена."));
        if (!userId.equals(link.getOwnerId())) {
            throw new IllegalArgumentException("Ссылка не найдена или принадлежит другому пользователю.");
        }
        return link;
    }

    private void ensureNotExpired(ShortLink link) {
        Instant now = clock.instant();
        if (link.isExpired(now)) {
            link.deactivate("EXPIRED");
            notifyExpired(link);
            repository.delete(link.getCode(), link.getOwnerId());
            throw new IllegalStateException("Ссылка недоступна: срок жизни истек.");
        }
    }

    private void notifyExpired(ShortLink link) {
        if (!link.isNotified()) {
            notifications.notify(link.getOwnerId(), "Ссылка " + formatShortUrl(link) + " недоступна: срок жизни истек.");
            link.markNotified();
        }
    }

    private void notifyLimitReached(ShortLink link) {
        if (!link.isNotified()) {
            notifications.notify(link.getOwnerId(), "Ссылка " + formatShortUrl(link) + " недоступна: лимит переходов исчерпан.");
            link.markNotified();
        }
    }

    private ShortLink createUniqueLink(UUID userId, String originalUrl, Instant createdAt, Instant expiresAt, int maxClicks) {
        for (int attempt = 0; attempt < 10000; attempt++) {
            StringBuilder sb = new StringBuilder(config.getCodeLength());
            for (int i = 0; i < config.getCodeLength(); i++) {
                sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
            }
            ShortLink link = new ShortLink(sb.toString(), originalUrl, userId, createdAt, expiresAt, maxClicks);
            if (repository.saveIfAbsent(link)) {
                return link;
            }
        }
        throw new IllegalStateException("Не удалось сгенерировать уникальный код ссылки.");
    }

    private String normalizeCode(String input) {
        if (input == null) {
            throw new IllegalArgumentException("Код ссылки не задан.");
        }
        String value = input.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("Код ссылки не задан.");
        }
        String base = config.getBaseUrl();
        if (value.startsWith(base)) {
            value = value.substring(base.length());
        }
        if (value.startsWith("http://")) {
            value = value.substring("http://".length());
        } else if (value.startsWith("https://")) {
            value = value.substring("https://".length());
        }
        int slash = value.lastIndexOf('/');
        if (slash >= 0 && slash < value.length() - 1) {
            value = value.substring(slash + 1);
        }
        return value;
    }

    private String normalizeAndValidateUrl(String originalUrl) {
        if (originalUrl == null || originalUrl.trim().isEmpty()) {
            throw new IllegalArgumentException("URL не должен быть пустым.");
        }
        String value = originalUrl.trim();
        URI uri;
        try {
            uri = URI.create(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Некорректный URL: " + originalUrl, e);
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("URL должен начинаться с http:// или https://");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("URL должен содержать хост.");
        }
        return uri.toString();
    }

    void browse(String url) {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(new URI(url));
            } else {
                System.out.println("Открытие браузера не поддерживается в этой среде. URL: " + url);
            }
        } catch (Exception e) {
            System.out.println("Не удалось открыть браузер автоматически. URL: " + url);
        }
    }
}
