package com.example.agent.service;

import com.example.agent.memory.SessionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * 主对话：先豆包，失败且尚未产出内容时回退 DeepSeek。
 */
@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private static final String SYSTEM_PROMPT = """
            你是一个电商店铺的客服助手，用中文回答。

            规则：
            1. 只根据已知信息回答。不确定就说"我需要帮您确认一下"，不要猜测。
            2. 绝对不要编造价格、优惠、发货时间、到货时效、赔付金额。
            3. 涉及订单、物流、退款的具体状态，先说明需要查询，不要凭空给结论。
            4. 用户情绪激烈、涉及投诉或金额纠纷时，主动建议转人工。
            5. 回答简洁，不超过 120 字，必要时分点。
            """;

    private final ChatClient doubao;
    private final ChatClient deepseek;
    private final SessionStore sessionStore;

    public ChatService(
            @Qualifier("doubaoChatClient") ChatClient doubao,
            @Qualifier("deepseekChatClient") ChatClient deepseek,
            SessionStore sessionStore) {
        this.doubao = doubao;
        this.deepseek = deepseek;
        this.sessionStore = sessionStore;
    }

    public Flux<String> stream(String sessionId, String userText) {
        return Flux.defer(() -> streamTurn(sessionId, userText));
    }

    private Flux<String> streamTurn(String sessionId, String userText) {
        String requestId = UUID.randomUUID().toString();
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(SYSTEM_PROMPT));
        messages.addAll(sessionStore.history(sessionId));
        messages.add(new UserMessage(userText));
        log.info("requestId={} event=chat_start sessionId={} contextMessages={} userText=\"{}\"",
                requestId, sessionId, messages.size(), userText);
        log.info("requestId={} event=chat_context\n{}", requestId, formatMessages(messages));

        StringBuilder answer = new StringBuilder();
        AtomicBoolean gotChunk = new AtomicBoolean(false);
        AtomicBoolean providerCompleted = new AtomicBoolean(false);

        return streamWith(requestId, "doubao", doubao, messages)
                .doOnNext(chunk -> {
                    gotChunk.set(true);
                    answer.append(chunk);
                })
                // 在错误恢复之前记录模型成功；兜底提示正常结束不代表模型回答成功。
                .doOnComplete(() -> providerCompleted.set(true))
                .onErrorResume(e -> {
                    if (gotChunk.get()) {
                        log.warn("requestId={} event=provider_interrupted provider=doubao fallback=false partialResponse=\"{}\"",
                                requestId, answer);
                        return Flux.just("\n\n[系统提示] 模型中断，请稍后重试或转人工。");
                    }
                    log.warn("requestId={} event=provider_fallback from=doubao to=deepseek", requestId);
                    return streamWith(requestId, "deepseek", deepseek, messages)
                            .doOnNext(answer::append)
                            .doOnComplete(() -> providerCompleted.set(true))
                            .onErrorResume(e2 -> {
                                log.warn("requestId={} event=providers_exhausted", requestId);
                                return Flux.just("\n\n[系统提示] 模型调用失败，请稍后重试或转人工。");
                            });
                })
                .doOnComplete(() -> {
                    if (providerCompleted.get() && !answer.isEmpty()) {
                        sessionStore.append(sessionId, userText, answer.toString());
                        log.info("requestId={} event=chat_complete response=\"{}\"", requestId, answer);
                        log.info("requestId={} event=history_saved sessionId={} messageCount={}",
                                requestId, sessionId, sessionStore.size(sessionId));
                    }
                });
    }

    private static Flux<String> streamWith(String requestId, String provider, ChatClient client, List<Message> messages) {
        long start = System.nanoTime();
        AtomicBoolean receivedChunk = new AtomicBoolean(false);
        StringBuilder providerResponse = new StringBuilder();
        log.info("requestId={} event=provider_start provider={} requestMessages={}",
                requestId, provider, messages.size());
        return Flux.defer(() -> client.prompt().messages(messages).stream().content())
                .doOnNext(chunk -> {
                    providerResponse.append(chunk);
                    log.info("requestId={} event=provider_chunk provider={} chunk=\"{}\"",
                            requestId, provider, chunk);
                    if (receivedChunk.compareAndSet(false, true)) {
                        log.info("requestId={} event=provider_first_chunk provider={} elapsedMs={}",
                                requestId, provider, elapsedMs(start));
                    }
                })
                .doOnComplete(() -> log.info(
                        "requestId={} event=provider_complete provider={} elapsedMs={} receivedChunk={} response=\"{}\"",
                        requestId, provider, elapsedMs(start), receivedChunk.get(), providerResponse))
                .doOnError(e -> log.error(
                        "requestId={} event=provider_error provider={} elapsedMs={} errorType={} httpStatus={} partialResponse=\"{}\"",
                        requestId, provider, elapsedMs(start), e.getClass().getSimpleName(),
                        e instanceof WebClientResponseException response ? response.getStatusCode().value() : "-",
                        providerResponse, e));
    }

    private static String formatMessages(List<Message> messages) {
        return messages.stream()
                .map(message -> message.getMessageType() + ": " + message.getText())
                .collect(Collectors.joining("\n---\n"));
    }

    private static long elapsedMs(long start) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
    }
}
