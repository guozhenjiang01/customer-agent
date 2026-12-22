package com.example.agent.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AiConfigTest {

    private final AiConfig config = new AiConfig();

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "${DEEPSEEK_API_KEY}", "${DEEPSEEK_API_KEY:${LLM_API_KEY}}"})
    void rejectsMissingOrUnresolvedDeepseekKey(String apiKey) {
        var props = properties();
        props.getDeepseek().setApiKey(apiKey);

        assertThatThrownBy(() -> config.deepseekChatClient(props))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DEEPSEEK_API_KEY")
                .hasMessageContaining("LLM_API_KEY")
                .hasMessageContaining("未配置");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "${DOUBAO_API_KEY}"})
    void rejectsMissingOrUnresolvedDoubaoKey(String apiKey) {
        var props = properties();
        props.getDoubao().setApiKey(apiKey);

        assertThatThrownBy(() -> config.doubaoChatClient(props))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DOUBAO_API_KEY")
                .hasMessageContaining("未配置");
    }

    @Test
    void configuredClientsCanBeCreatedWithoutCallingProviders() {
        var props = properties();

        assertThat(config.deepseekChatClient(props)).isNotNull();
        assertThat(config.doubaoChatClient(props)).isNotNull();
    }

    private static LlmProperties properties() {
        var props = new LlmProperties();
        for (var provider : new LlmProperties.Provider[]{props.getDeepseek(), props.getDoubao()}) {
            provider.setBaseUrl("http://127.0.0.1:1");
            provider.setApiKey("test-only-not-a-real-key");
            provider.setModel("test-model");
        }
        return props;
    }
}
