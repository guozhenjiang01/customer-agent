package com.example.agent.memory;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 会话记忆：一个内存版的滑动窗口。
 *
 * 为什么不用框架自带的 ChatMemory？
 * 因为你要亲眼看到两件事：
 *   1）每轮请求都要把历史消息重新打包发给模型 —— token 是线性增长的；
 *   2）窗口一截断，模型就会"失忆" —— 这正是后面要做摘要压缩的原因。
 *
 * 上生产换成 Redis：key = sessionId，value = 消息列表 JSON，加 TTL。
 */
@Component
public class SessionStore {

    /** 最多保留多少条消息（一问一答算 2 条），即 10 轮 */
    private static final int MAX_MESSAGES = 20;

    private final Map<String, Deque<Message>> sessions = new ConcurrentHashMap<>();

    public List<Message> history(String sessionId) {
        Deque<Message> queue = sessions.get(sessionId);
        if (queue == null) {
            return List.of();
        }
        synchronized (queue) {
            return new ArrayList<>(queue);
        }
    }

    public void append(String sessionId, String userText, String assistantText) {
        Deque<Message> queue = sessions.computeIfAbsent(sessionId, k -> new ArrayDeque<>());
        synchronized (queue) {
            queue.addLast(new UserMessage(userText));
            queue.addLast(new AssistantMessage(assistantText));
            while (queue.size() > MAX_MESSAGES) {
                queue.pollFirst();
            }
        }
    }

    public void clear(String sessionId) {
        sessions.remove(sessionId);
    }

    public int size(String sessionId) {
        Deque<Message> queue = sessions.get(sessionId);
        if (queue == null) {
            return 0;
        }
        synchronized (queue) {
            return queue.size();
        }
    }
}
