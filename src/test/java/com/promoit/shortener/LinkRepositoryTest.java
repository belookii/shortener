package com.promoit.shortener;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LinkRepositoryTest {

    @Test
    void saveAndFindByCode() {
        LinkRepository repo = new LinkRepository();
        UUID owner = UUID.randomUUID();
        ShortLink link = new ShortLink("abc123", "https://example.com", owner, Instant.now(), Instant.now().plusSeconds(3600), 5);
        repo.save(link);
        assertTrue(repo.findByCode("abc123").isPresent());
        assertEquals("abc123", repo.findByCode("abc123").get().getCode());
    }

    @Test
    void delete_onlyOwner() {
        LinkRepository repo = new LinkRepository();
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        ShortLink link = new ShortLink("abc123", "https://example.com", owner, Instant.now(), Instant.now().plusSeconds(3600), 5);
        repo.save(link);
        assertFalse(repo.delete("abc123", other));
        assertTrue(repo.delete("abc123", owner));
        assertTrue(repo.findByCode("abc123").isEmpty());
    }

    @Test
    void findByOwner_returnsOnlyOwnersLinks() {
        LinkRepository repo = new LinkRepository();
        UUID owner1 = UUID.randomUUID();
        UUID owner2 = UUID.randomUUID();
        repo.save(new ShortLink("a", "https://a", owner1, Instant.now(), Instant.now().plusSeconds(3600), 5));
        repo.save(new ShortLink("b", "https://b", owner2, Instant.now(), Instant.now().plusSeconds(3600), 5));
        repo.save(new ShortLink("c", "https://c", owner1, Instant.now(), Instant.now().plusSeconds(3600), 5));
        assertEquals(2, repo.findByOwner(owner1).size());
        assertEquals(1, repo.findByOwner(owner2).size());
    }
}
