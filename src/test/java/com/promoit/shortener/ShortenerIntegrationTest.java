package com.promoit.shortener;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShortenerIntegrationTest {

    static class MutableClock extends Clock {
        private Instant instant;
        private final ZoneOffset zone = ZoneOffset.UTC;

        MutableClock(Instant instant) {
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

    private TestableLinkService newService(MutableClock clock) {
        AppConfig config = new AppConfig("clck.ru/", Duration.ofMinutes(5), 10, 6, Duration.ofSeconds(30));
        return new TestableLinkService(config, new LinkRepository(), new NotificationService(), clock);
    }

    @Test
    void fullScenario_twoUsersMultipleLinksOpenLimitAndOwnerRights() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        TestableLinkService service = newService(clock);
        UUID owner = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();

        ShortLink first = service.createShortLink(owner, "https://example.com/docs", 2, null);
        ShortLink second = service.createShortLink(owner, "https://example.com/about", 2, null);
        ShortLink sameUrlByOtherUser = service.createShortLink(otherUser, "https://example.com/docs", 2, null);

        assertEquals(2, service.listUserLinks(owner).size());
        assertNotEquals(first.getCode(), sameUrlByOtherUser.getCode());

        assertEquals("https://example.com/docs", service.openLink(first.getCode()));
        assertEquals("https://example.com/docs", service.lastBrowsed);

        assertThrows(IllegalArgumentException.class, () -> service.updateLimit(otherUser, first.getCode(), 5));
        assertFalse(service.deleteLink(otherUser, first.getCode()));
        assertTrue(service.findByCode(first.getCode()).isPresent());

        service.updateLimit(owner, first.getCode(), 1);
        assertTrue(first.getClickCount() >= first.getMaxClicks());
        assertThrows(IllegalStateException.class, () -> service.openLink(first.getCode()));
        assertTrue(service.drainNotifications(owner).stream().anyMatch(n -> n.contains("лимит")));

        assertTrue(service.deleteLink(owner, second.getCode()));
        assertFalse(service.findByCode(second.getCode()).isPresent());
    }

    @Test
    void fullScenario_ttlExpiresLinkIsRemovedAndOwnerIsNotified() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        TestableLinkService service = newService(clock);
        UUID owner = UUID.randomUUID();

        ShortLink link = service.createShortLink(owner, "https://example.com", 5, 1L);
        clock.plus(Duration.ofMinutes(2));

        assertEquals(1, service.cleanupExpired());
        assertFalse(service.findByCode(link.getCode()).isPresent());
        assertTrue(service.drainNotifications(owner).stream().anyMatch(n -> n.contains("срок")));
    }
}
