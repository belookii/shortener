package com.promoit.shortener;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LinkServiceTest {

    private AppConfig config;
    private LinkRepository repository;
    private NotificationService notifications;
    private MutableClock clock;
    private TestableLinkService service;
    private UUID user1;
    private UUID user2;

    static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneOffset zone = ZoneOffset.UTC;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void setInstant(Instant instant) {
            this.instant = instant;
        }

        void plus(Duration duration) {
            this.instant = this.instant.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return zone;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    static class TestableLinkService extends LinkService {
        String lastBrowsed;

        TestableLinkService(AppConfig config, LinkRepository repository, NotificationService notifications, Clock clock) {
            super(config, repository, notifications, clock);
        }

        @Override
        void browse(String url) {
            lastBrowsed = url;
        }
    }

    @BeforeEach
    void setUp() {
        config = new AppConfig("clck.ru/", Duration.ofMinutes(5), 10, 6, Duration.ofSeconds(30));
        repository = new LinkRepository();
        notifications = new NotificationService();
        clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        service = new TestableLinkService(config, repository, notifications, clock);
        user1 = UUID.randomUUID();
        user2 = UUID.randomUUID();
    }

    @Test
    void createShortLink_returnsUniqueCodeAndStoresLink() {
        ShortLink link = service.createShortLink(user1, "https://example.com", null, null);
        assertNotNull(link.getCode());
        assertEquals(6, link.getCode().length());
        assertEquals("https://example.com", link.getOriginalUrl());
        assertEquals(user1, link.getOwnerId());
        assertEquals(10, link.getMaxClicks());
        assertEquals(Instant.parse("2026-01-01T00:05:00Z"), link.getExpiresAt());
    }

    @Test
    void sameUrlDifferentUsers_getDifferentCodes() {
        ShortLink a = service.createShortLink(user1, "https://example.com/same", 5, 5L);
        ShortLink b = service.createShortLink(user2, "https://example.com/same", 5, 5L);
        assertNotEquals(a.getCode(), b.getCode());
        assertEquals(a.getOriginalUrl(), b.getOriginalUrl());
        assertNotEquals(a.getOwnerId(), b.getOwnerId());
    }

    @Test
    void sameUserCanCreateMultipleLinks() {
        ShortLink a = service.createShortLink(user1, "https://example.com/a", 5, 5L);
        ShortLink b = service.createShortLink(user1, "https://example.com/b", 5, 5L);
        List<ShortLink> links = service.listUserLinks(user1);
        assertEquals(2, links.size());
        assertTrue(links.stream().anyMatch(l -> l.getCode().equals(a.getCode())));
        assertTrue(links.stream().anyMatch(l -> l.getCode().equals(b.getCode())));
    }

    @Test
    void openLink_redirectsAndIncrementsClickCount() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 2, 5L);
        String redirected = service.openLink(link.getCode());
        assertEquals("https://example.com", redirected);
        assertEquals("https://example.com", service.lastBrowsed);
        assertEquals(1, link.getClickCount());
    }

    @Test
    void openLink_blocksAfterLimitReached() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 1, 5L);
        service.openLink(link.getCode());
        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.openLink(link.getCode()));
        assertTrue(ex.getMessage().contains("лимит"));
    }

    @Test
    void limitReached_createsNotification() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 1, 5L);
        service.openLink(link.getCode());
        List<String> notes = service.drainNotifications(user1);
        assertFalse(notes.isEmpty());
        assertTrue(notes.get(0).contains("лимит"));
    }

    @Test
    void expiredLink_isRemovedAndNotifiedOnOpen() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 1L);
        String code = link.getCode();
        clock.plus(Duration.ofMinutes(2));
        // Cleanup may remove expired links before open; both behaviors are acceptable.
        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.openLink(code));
        assertTrue(ex.getMessage().contains("срок") || ex.getMessage().contains("не найдена"));
        List<String> notes = service.drainNotifications(user1);
        assertTrue(notes.stream().anyMatch(n -> n.contains("срок")));
        assertTrue(service.findByCode(code).isEmpty());
    }

    @Test
    void cleanupExpired_removesExpiredLinksAndNotifiesOwner() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 1L);
        clock.plus(Duration.ofMinutes(2));
        int removed = service.cleanupExpired();
        assertEquals(1, removed);
        assertTrue(service.findByCode(link.getCode()).isEmpty());
        List<String> notes = service.drainNotifications(user1);
        assertTrue(notes.stream().anyMatch(n -> n.contains("срок")));
    }

    @Test
    void deleteLink_onlyOwnerCanDelete() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 5L);
        assertFalse(service.deleteLink(user2, link.getCode()));
        assertTrue(service.findByCode(link.getCode()).isPresent());
        assertTrue(service.deleteLink(user1, link.getCode()));
        assertTrue(service.findByCode(link.getCode()).isEmpty());
    }

    @Test
    void updateLimit_onlyOwnerCanUpdate() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 5L);
        assertThrows(IllegalArgumentException.class, () -> service.updateLimit(user2, link.getCode(), 10));
        ShortLink updated = service.updateLimit(user1, link.getCode(), 10);
        assertEquals(10, updated.getMaxClicks());
    }

    @Test
    void updateLimit_rejectsInvalidValue() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 5L);
        assertThrows(IllegalArgumentException.class, () -> service.updateLimit(user1, link.getCode(), 0));
        assertThrows(IllegalArgumentException.class, () -> service.updateLimit(user1, link.getCode(), -1));
    }

    @Test
    void createShortLink_validatesUrl() {
        assertThrows(IllegalArgumentException.class, () -> service.createShortLink(user1, "", 5, 5L));
        assertThrows(IllegalArgumentException.class, () -> service.createShortLink(user1, "ftp://example.com", 5, 5L));
        assertThrows(IllegalArgumentException.class, () -> service.createShortLink(user1, "not-a-url", 5, 5L));
    }

    @Test
    void openLink_acceptsShortUrlFormat() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 5L);
        String redirected = service.openLink("clck.ru/" + link.getCode());
        assertEquals("https://example.com", redirected);
    }

    @Test
    void formatShortUrl_usesConfiguredBaseUrl() {
        ShortLink link = service.createShortLink(user1, "https://example.com", 5, 5L);
        assertEquals("clck.ru/" + link.getCode(), service.formatShortUrl(link));
    }

    @Test
    void listUserLinks_excludesExpiredLinksAfterCleanup() {
        service.createShortLink(user1, "https://example.com/1", 5, 1L);
        service.createShortLink(user1, "https://example.com/2", 5, 5L);
        clock.plus(Duration.ofMinutes(2));
        List<ShortLink> links = service.listUserLinks(user1);
        assertEquals(1, links.size());
        assertEquals("https://example.com/2", links.get(0).getOriginalUrl());
    }
}
