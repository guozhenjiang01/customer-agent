package com.example.agent.model;

/**
 * 一次提问的入参。
 * sessionId 由前端生成，代表"一个访客的这段对话"，后面接工具、接 RAG 都靠它串起来。
 */
public record ChatRequest(String sessionId, String message) {
}
