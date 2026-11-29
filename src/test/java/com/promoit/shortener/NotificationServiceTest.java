package com.promoit.shortener;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class NotificationServiceTest {

    @Test
    void drain_returnsAndClearsNotifications() {
        NotificationService service = new NotificationService();
        UUID user = UUID.randomUUID();
        service.notify(user, "msg1");
        service.notify(user, "msg2");

        List<String> drained = service.drain(user);
        assertEquals(List.of("msg1", "msg2"), drained);
        assertTrue(service.drain(user).isEmpty());
    }

    @Test
    void drain_emptyForUnknownUser() {
        NotificationService service = new NotificationService();
        assertTrue(service.drain(UUID.randomUUID()).isEmpty());
    }
}
