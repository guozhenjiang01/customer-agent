package com.example.agent.config;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.openai.api.OpenAiApi;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
@EnableConfigurationProperties(LlmProperties.class)
public class AiConfig {

    @Bean
    ChatClient deepseekChatClient(LlmProperties props) {
        return build(props.getDeepseek());
    }

    @Bean
    ChatClient doubaoChatClient(LlmProperties props) {
        return build(props.getDoubao());
    }

    private static ChatClient build(LlmProperties.Provider p) {
        var apiBuilder = OpenAiApi.builder()
                .baseUrl(p.getBaseUrl())
                .apiKey(p.getApiKey());
        if (StringUtils.hasText(p.getCompletionsPath())) {
            apiBuilder.completionsPath(p.getCompletionsPath());
        }

        var model = OpenAiChatModel.builder()
                .openAiApi(apiBuilder.build())
                .defaultOptions(OpenAiChatOptions.builder()
                        .model(p.getModel())
                        .temperature(p.getTemperature())
                        .build())
                .build();

        return ChatClient.builder(model).build();
    }
}
