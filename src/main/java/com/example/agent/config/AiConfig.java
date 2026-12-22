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
        return build(props.getDeepseek(), "DEEPSEEK_API_KEY（兼容 LLM_API_KEY）");
    }

    @Bean
    ChatClient doubaoChatClient(LlmProperties props) {
        return build(props.getDoubao(), "DOUBAO_API_KEY");
    }

    private static ChatClient build(LlmProperties.Provider p, String keyVariable) {
        // 缺少环境变量时在启动阶段报错，避免把未解析的占位符当作密钥发给供应商。
        if (!StringUtils.hasText(p.getApiKey()) || p.getApiKey().contains("${")) {
            throw new IllegalArgumentException(
                    "模型 API Key 未配置：请在启动环境设置 " + keyVariable + "，然后重启服务。");
        }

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
