package com.promoit.shortener;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public class ShortLink {
    private final String code;
    private final String originalUrl;
    private final UUID ownerId;
    private final Instant createdAt;
    private Instant expiresAt;
    private int maxClicks;
    private int clickCount;
    private boolean active;
    private boolean notified;

    public ShortLink(String code, String originalUrl, UUID ownerId, Instant createdAt, Instant expiresAt, int maxClicks) {
        this.code = Objects.requireNonNull(code, "code");
        this.originalUrl = Objects.requireNonNull(originalUrl, "originalUrl");
        this.ownerId = Objects.requireNonNull(ownerId, "ownerId");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        if (maxClicks <= 0) {
            throw new IllegalArgumentException("maxClicks must be > 0");
        }
        this.maxClicks = maxClicks;
        this.clickCount = 0;
        this.active = true;
        this.notified = false;
    }

    public synchronized boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    public synchronized boolean isLimitReached() {
        return clickCount >= maxClicks;
    }

    public synchronized boolean isAvailable(Instant now) {
        return active && !isExpired(now) && !isLimitReached();
    }

    public synchronized String status(Instant now) {
        if (!active) {
            return notified ? "INACTIVE (notified)" : "INACTIVE";
        }
        if (isExpired(now)) {
            return "EXPIRED";
        }
        if (isLimitReached()) {
            return "LIMIT_REACHED";
        }
        return "ACTIVE";
    }

    public synchronized void deactivate(String reason) {
        this.active = false;
    }

    public synchronized void markNotified() {
        this.notified = true;
    }

    public String getCode() {
        return code;
    }

    public String getOriginalUrl() {
        return originalUrl;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public synchronized Instant getExpiresAt() {
        return expiresAt;
    }

    public synchronized void setExpiresAt(Instant expiresAt) {
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
    }

    public synchronized int getMaxClicks() {
        return maxClicks;
    }

    public synchronized void setMaxClicks(int maxClicks) {
        if (maxClicks <= 0) {
            throw new IllegalArgumentException("maxClicks must be > 0");
        }
        this.maxClicks = maxClicks;
    }

    public synchronized int getClickCount() {
        return clickCount;
    }

    public synchronized void incrementClickCount() {
        this.clickCount++;
    }

    public synchronized boolean isActive() {
        return active;
    }

    public synchronized boolean isNotified() {
        return notified;
    }
}
