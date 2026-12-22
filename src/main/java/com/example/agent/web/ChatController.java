package com.example.agent.web;

import com.example.agent.memory.SessionStore;
import com.example.agent.model.ChatRequest;
import com.example.agent.service.ChatService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;

/**
 * SSE 接口。为什么不用 WebSocket？
 * 客服场景是"一问一答"，单向推流就够，SSE 更简单，还能走普通 HTTP 网关。
 */
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private final ChatService chatService;
    private final SessionStore sessionStore;

    public ChatController(ChatService chatService, SessionStore sessionStore) {
        this.chatService = chatService;
        this.sessionStore = sessionStore;
    }

    @PostMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestBody ChatRequest request) {
        // 0L 表示不设置 HTTP 异步请求超时，不影响模型客户端自身的超时设置。
        SseEmitter emitter = new SseEmitter(0L);

        if (request.sessionId() == null || request.sessionId().isBlank()
                || request.message() == null || request.message().isBlank()) {
            emitter.completeWithError(new IllegalArgumentException("sessionId 和 message 不能为空"));
            return emitter;
        }

        // subscribe 触发本项目的模型调用，三个回调依次处理：收到内容、异常、正常结束。
        chatService.stream(request.sessionId(), request.message())
                .subscribe(
                        // onNext：每收到一段文字，就通过 SSE 推送给前端。
                        chunk -> {
                            try {
                                emitter.send(SseEmitter.event().data(chunk));
                            } catch (Exception e) {
                                // 发送失败时结束响应；取消上游订阅的逻辑仍待补齐。
                                emitter.completeWithError(e);
                            }
                        },
                        // onError：处理 Service 未恢复的异常，结束响应。
                        emitter::completeWithError,
                        // onComplete：流正常结束；包括兜底提示发送完毕，不等于业务成功。
                        emitter::complete
                );

        // HTTP 异步请求超时时结束响应；当前设为 0L，通常不会触发。
        emitter.onTimeout(emitter::complete);
        return emitter;
    }

    /** 调试用：看当前会话到底存了多少条消息，理解上下文是怎么膨胀的 */
    @GetMapping("/{sessionId}/debug")
    public Map<String, Object> debug(@PathVariable String sessionId) {
        return Map.of(
                "sessionId", sessionId,
                "messageCount", sessionStore.size(sessionId)
        );
    }

    @DeleteMapping("/{sessionId}")
    public Map<String, Object> reset(@PathVariable String sessionId) {
        sessionStore.clear(sessionId);
        return Map.of("sessionId", sessionId, "cleared", true);
    }
}
