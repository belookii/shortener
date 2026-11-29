package com.promoit.shortener;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class LinkRepository {
    private final Map<String, ShortLink> byCode = new ConcurrentHashMap<>();

    public void save(ShortLink link) {
        byCode.put(link.getCode(), link);
    }

    public boolean saveIfAbsent(ShortLink link) {
        return byCode.putIfAbsent(link.getCode(), link) == null;
    }

    public Optional<ShortLink> findByCode(String code) {
        return Optional.ofNullable(byCode.get(code));
    }

    public boolean existsByCode(String code) {
        return byCode.containsKey(code);
    }

    public List<ShortLink> findByOwner(UUID ownerId) {
        List<ShortLink> result = new ArrayList<>();
        for (ShortLink link : byCode.values()) {
            if (ownerId.equals(link.getOwnerId())) {
                result.add(link);
            }
        }
        result.sort(Comparator.comparing(ShortLink::getCreatedAt).reversed());
        return result;
    }

    public List<ShortLink> findAll() {
        return new ArrayList<>(byCode.values());
    }

    public boolean delete(String code, UUID ownerId) {
        ShortLink link = byCode.get(code);
        if (link == null || !ownerId.equals(link.getOwnerId())) {
            return false;
        }
        return byCode.remove(code, link);
    }

    public int cleanupExpired(Instant now) {
        int removed = 0;
        for (ShortLink link : byCode.values()) {
            synchronized (link) {
                if (link.isExpired(now)) {
                    if (byCode.remove(link.getCode(), link)) {
                        removed++;
                    }
                }
            }
        }
        return removed;
    }
}
