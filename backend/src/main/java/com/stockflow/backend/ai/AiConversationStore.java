package com.stockflow.backend.ai;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Component
public class AiConversationStore {
    static final int MAX_TURNS = 5;
    static final int MAX_CHARACTERS = 12000;
    private static final int MAX_SESSIONS = 256;
    private static final Duration TTL = Duration.ofMinutes(30);
    private final Map<Key, Conversation> sessions = new HashMap<>();
    private final Clock clock;

    public AiConversationStore() { this(Clock.systemUTC()); }
    AiConversationStore(Clock clock) { this.clock = clock; }

    public synchronized Conversation acquire(long userId, String id) {
        Instant now = clock.instant();
        sessions.values().removeIf(session -> !session.busy && session.lastUsed.plus(TTL).isBefore(now));
        Key key = new Key(userId, id == null ? UUID.randomUUID().toString() : id);
        Conversation session = sessions.get(key);
        if (session == null) {
            if (id != null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "对话不存在或已过期，请新建对话");
            if (sessions.size() >= MAX_SESSIONS) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "当前对话较多，请稍后重试");
            session = new Conversation(key, now);
            sessions.put(key, session);
        }
        if (session.busy) throw new ResponseStatusException(HttpStatus.CONFLICT, "此对话正在回答，请等待完成");
        session.busy = true;
        session.lastUsed = now;
        return session;
    }

    public synchronized void release(Conversation session) {
        session.busy = false;
        session.lastUsed = clock.instant();
        if (session.messages.isEmpty()) sessions.remove(session.key, session);
    }

    public synchronized void delete(long userId, String id) {
        Conversation session = sessions.get(new Key(userId, id));
        if (session == null) return;
        if (session.busy) throw new ResponseStatusException(HttpStatus.CONFLICT, "此对话正在回答，请等待完成");
        sessions.remove(session.key);
    }

    private record Key(long userId, String id) {}

    public static final class Conversation {
        private final Key key;
        private final List<Message> messages = new ArrayList<>();
        private Instant lastUsed;
        private boolean busy;
        private Conversation(Key key, Instant now) { this.key = key; this.lastUsed = now; }
        public String id() { return key.id(); }
        public List<Message> history() { return List.copyOf(messages); }
        public void remember(String question, String answer) {
            messages.add(new UserMessage(question));
            messages.add(new AssistantMessage(answer.length() > 4000 ? answer.substring(0, 4000) + "[历史回答已截断]" : answer));
            while (messages.size() > MAX_TURNS * 2 || characters() > MAX_CHARACTERS) {
                messages.subList(0, 2).clear();
            }
        }
        private int characters() { return messages.stream().mapToInt(message -> message.getText().length()).sum(); }
    }
}
