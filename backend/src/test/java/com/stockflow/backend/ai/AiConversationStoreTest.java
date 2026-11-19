package com.stockflow.backend.ai;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class AiConversationStoreTest {
    @Test
    void conversationIsScopedToUserAndId() {
        var store = new AiConversationStore();
        var first = store.acquire(1L, null);
        first.remember("我的SKU是SKU-1", "好的");
        store.release(first);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> store.acquire(2L, first.id())).getStatusCode().value());
        store.delete(2L, first.id());
        var own = store.acquire(1L, first.id());
        assertEquals(2, own.history().size());
        store.release(own);
        var other = store.acquire(1L, null);
        assertTrue(other.history().isEmpty());
        store.release(other);
    }

    @Test
    void retainsAtMostFiveCompleteTurnsAndCharacterBudget() {
        var store = new AiConversationStore();
        var session = store.acquire(1L, null);
        for (int index = 0; index < 7; index++) session.remember("问题" + index, "回答" + index);
        assertEquals(10, session.history().size());
        assertEquals("问题2", session.history().getFirst().getText());
        for (int index = 0; index < 5; index++) session.remember("x".repeat(2000), "y".repeat(10000));
        assertTrue(session.history().stream().mapToInt(message -> message.getText().length()).sum() <= 12000);
        assertEquals(0, session.history().size() % 2);
        store.release(session);
    }

    @Test
    void sameConversationRejectsConcurrentRequestAndDelete() {
        var store = new AiConversationStore();
        var session = store.acquire(1L, null);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> store.acquire(1L, session.id())).getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> store.delete(1L, session.id())).getStatusCode().value());
        session.remember("问题", "回答");
        store.release(session);
        store.delete(1L, session.id());
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> store.acquire(1L, session.id())).getStatusCode().value());
    }

    @Test
    void expiresIdleSessionsButNotInFlightRequests() {
        var clock = new MutableClock();
        var store = new AiConversationStore(clock);
        var session = store.acquire(1L, null);
        session.remember("问题", "回答");
        store.release(session);
        clock.now = clock.now.plus(Duration.ofMinutes(31));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> store.acquire(1L, session.id())).getStatusCode().value());
        var running = store.acquire(1L, null);
        clock.now = clock.now.plus(Duration.ofMinutes(31));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> store.acquire(1L, running.id())).getStatusCode().value());
        store.release(running);
    }

    @Test
    void emptyFailedConversationsAreRemovedAndCapacityIsBounded() {
        var store = new AiConversationStore();
        var empty = store.acquire(1L, null);
        store.release(empty);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> store.acquire(1L, empty.id())).getStatusCode().value());
        for (int index = 0; index < 256; index++) {
            var session = store.acquire(1L, null);
            session.remember("问题", "回答");
            store.release(session);
        }
        assertEquals(503, assertThrows(ResponseStatusException.class,
                () -> store.acquire(1L, null)).getStatusCode().value());
    }

    private static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-18T00:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
}
