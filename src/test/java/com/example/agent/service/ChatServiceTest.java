package com.example.agent.service;

import com.example.agent.memory.SessionStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class ChatServiceTest {

    private final SessionStore sessions = new SessionStore();

    @Test
    void logsSuccessfulDoubaoStream(CapturedOutput output) {
        var service = new ChatService(client(Flux.just("测试回复", "。")),
                client(Flux.error(new AssertionError("Unexpected fallback"))), sessions);

        assertThat(service.stream("test", "测试消息").collectList().block(Duration.ofSeconds(2)))
                .containsExactly("测试回复", "。");
        assertThat(sessions.size("test")).isEqualTo(2);
        assertThat(output.getOut())
                .contains("event=chat_start", "event=provider_start provider=doubao",
                        "event=provider_first_chunk provider=doubao", "event=provider_complete provider=doubao",
                        "event=history_saved", "userText=\"测试消息\"", "chunk=\"测试回复\"",
                        "response=\"测试回复。\"")
                .doesNotContain("event=provider_fallback");
    }

    @Test
    void logsFallbackBeforeFirstChunk(CapturedOutput output) {
        var error = WebClientResponseException.create(404, "private upstream details", null, null, null);
        var service = new ChatService(client(Flux.error(error)),
                client(Flux.just("回退回复")), sessions);

        assertThat(service.stream("test", "测试消息").collectList().block(Duration.ofSeconds(2)))
                .containsExactly("回退回复");
        assertThat(sessions.size("test")).isEqualTo(2);
        assertThat(output.getOut())
                .containsSubsequence("event=provider_error provider=doubao",
                        "event=provider_fallback from=doubao to=deepseek",
                        "event=provider_start provider=deepseek", "event=provider_complete provider=deepseek")
                .contains("httpStatus=404", "private upstream details", "response=\"回退回复\"");
    }

    @Test
    void logsInterruptedStreamWithoutFallingBack(CapturedOutput output) {
        var chunks = Flux.just("部分回复").concatWith(Flux.error(new IllegalStateException()));
        var service = new ChatService(client(chunks), client(Flux.error(new AssertionError("Unexpected fallback"))), sessions);

        assertThat(service.stream("test", "测试消息").collectList().block(Duration.ofSeconds(2)))
                .containsExactly("部分回复", "\n\n[系统提示] 模型中断，请稍后重试或转人工。");
        assertThat(sessions.history("test")).isEmpty();
        assertThat(output.getOut())
                .contains("event=provider_interrupted provider=doubao fallback=false")
                .doesNotContain("event=provider_fallback", "event=provider_start provider=deepseek");
    }

    @Test
    void interruptedFallbackPreservesOnlyEarlierSuccessfulTurns() {
        sessions.append("test", "上一轮问题", "上一轮完整回答");
        var previousHistory = sessions.history("test");
        var fallback = Flux.just("未完成的回退回复")
                .concatWith(Flux.error(new IllegalStateException("interrupted")));
        var service = new ChatService(client(Flux.error(new IllegalStateException())),
                client(fallback), sessions);

        assertThat(service.stream("test", "新问题").collectList().block(Duration.ofSeconds(2)))
                .containsExactly("未完成的回退回复", "\n\n[系统提示] 模型调用失败，请稍后重试或转人工。");
        assertThat(sessions.history("test")).containsExactlyElementsOf(previousHistory);
    }

    @Test
    void bothProvidersFailWithoutCreatingHistory() {
        var service = new ChatService(client(Flux.error(new IllegalStateException())),
                client(Flux.error(new IllegalStateException())), sessions);

        assertThat(service.stream("test", "测试消息").collectList().block(Duration.ofSeconds(2)))
                .containsExactly("\n\n[系统提示] 模型调用失败，请稍后重试或转人工。");
        assertThat(sessions.history("test")).isEmpty();
    }

    @Test
    void cancellationDoesNotSavePartialAnswer() {
        var service = new ChatService(client(Flux.just("部分回复").concatWith(Flux.never())),
                client(Flux.error(new AssertionError("Unexpected fallback"))), sessions);

        assertThat(service.stream("test", "测试消息").take(1).collectList().block(Duration.ofSeconds(2)))
                .containsExactly("部分回复");
        assertThat(sessions.history("test")).isEmpty();
    }

    @Test
    void successfulTurnSavesCompleteAnswerWithoutSystemNotice() {
        var service = new ChatService(client(Flux.error(new IllegalStateException())),
                client(Flux.just("完整", "回答")), sessions);

        service.stream("test", "测试消息").collectList().block(Duration.ofSeconds(2));

        assertThat(sessions.history("test")).extracting(message -> message.getText())
                .containsExactly("测试消息", "完整回答");
    }

    private static ChatClient client(Flux<String> chunks) {
        return ChatClient.create(new ChatModel() {
            @Override
            public ChatResponse call(Prompt prompt) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Flux<ChatResponse> stream(Prompt prompt) {
                return chunks.map(text -> new ChatResponse(List.of(new Generation(new AssistantMessage(text)))));
            }
        });
    }
}
