package com.example.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "app.llm")
public class LlmProperties {

    private Provider deepseek = new Provider();
    private Provider doubao = new Provider();

    @Data
    public static class Provider {
        private String baseUrl;
        private String apiKey;
        private String model;
        private Double temperature = 0.3;
        /** 默认 /v1/chat/completions；豆包方舟要设成 /chat/completions */
        private String completionsPath;
    }
}
