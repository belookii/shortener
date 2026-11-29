package com.promoit.shortener;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Properties;

public class AppConfig {
    private final String baseUrl;
    private final Duration defaultTtl;
    private final int defaultMaxClicks;
    private final int codeLength;
    private final Duration cleanupInterval;

    public AppConfig(String baseUrl, Duration defaultTtl, int defaultMaxClicks, int codeLength, Duration cleanupInterval) {
        this.baseUrl = baseUrl;
        this.defaultTtl = defaultTtl;
        this.defaultMaxClicks = defaultMaxClicks;
        this.codeLength = codeLength;
        this.cleanupInterval = cleanupInterval;
    }

    public static AppConfig load() {
        Properties properties = new Properties();
        try (InputStream input = AppConfig.class.getClassLoader().getResourceAsStream("application.properties")) {
            if (input != null) {
                properties.load(input);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load application.properties", e);
        }

        String baseUrl = properties.getProperty("app.baseUrl", "clck.ru/").trim();
        long ttlMinutes = parseLong(properties.getProperty("app.defaultTtlMinutes"), 5, "app.defaultTtlMinutes");
        int defaultMaxClicks = (int) parseLong(properties.getProperty("app.defaultMaxClicks"), 10, "app.defaultMaxClicks");
        int codeLength = (int) parseLong(properties.getProperty("app.codeLength"), 6, "app.codeLength");
        long cleanupSeconds = parseLong(properties.getProperty("app.cleanupIntervalSeconds"), 30, "app.cleanupIntervalSeconds");

        if (ttlMinutes <= 0) {
            throw new IllegalArgumentException("app.defaultTtlMinutes must be > 0");
        }
        if (defaultMaxClicks <= 0) {
            throw new IllegalArgumentException("app.defaultMaxClicks must be > 0");
        }
        if (codeLength < 4) {
            throw new IllegalArgumentException("app.codeLength must be >= 4");
        }
        if (cleanupSeconds <= 0) {
            throw new IllegalArgumentException("app.cleanupIntervalSeconds must be > 0");
        }

        return new AppConfig(baseUrl, Duration.ofMinutes(ttlMinutes), defaultMaxClicks, codeLength, Duration.ofSeconds(cleanupSeconds));
    }

    private static long parseLong(String value, long defaultValue, String name) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number for " + name + ": " + value, e);
        }
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public Duration getDefaultTtl() {
        return defaultTtl;
    }

    public int getDefaultMaxClicks() {
        return defaultMaxClicks;
    }

    public int getCodeLength() {
        return codeLength;
    }

    public Duration getCleanupInterval() {
        return cleanupInterval;
    }
}
