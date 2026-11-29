package com.promoit.shortener;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;

class AppConfigTest {

    @Test
    void load_readsDefaultsFromClasspath() {
        AppConfig config = AppConfig.load();
        assertEquals("clck.ru/", config.getBaseUrl());
        assertEquals(Duration.ofMinutes(5), config.getDefaultTtl());
        assertEquals(10, config.getDefaultMaxClicks());
        assertEquals(6, config.getCodeLength());
        assertEquals(Duration.ofSeconds(30), config.getCleanupInterval());
    }

    @Test
    void constructor_allowsCustomValues() {
        AppConfig config = new AppConfig("short.ly/", Duration.ofHours(1), 3, 8, Duration.ofSeconds(5));
        assertEquals("short.ly/", config.getBaseUrl());
        assertEquals(Duration.ofHours(1), config.getDefaultTtl());
        assertEquals(3, config.getDefaultMaxClicks());
        assertEquals(8, config.getCodeLength());
        assertEquals(Duration.ofSeconds(5), config.getCleanupInterval());
    }
}
