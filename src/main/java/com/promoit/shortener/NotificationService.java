package com.promoit.shortener;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class NotificationService {
    private final Map<UUID, List<String>> notificationsByUser = new ConcurrentHashMap<>();

    public void notify(UUID userId, String message) {
        notificationsByUser.computeIfAbsent(userId, id -> Collections.synchronizedList(new ArrayList<>())).add(message);
    }

    public List<String> drain(UUID userId) {
        List<String> list = notificationsByUser.get(userId);
        if (list == null) {
            return Collections.emptyList();
        }
        synchronized (list) {
            if (list.isEmpty()) {
                return Collections.emptyList();
            }
            List<String> copy = new ArrayList<>(list);
            list.clear();
            return copy;
        }
    }

    public List<String> peek(UUID userId) {
        List<String> list = notificationsByUser.get(userId);
        if (list == null) {
            return Collections.emptyList();
        }
        synchronized (list) {
            return new ArrayList<>(list);
        }
    }
}
