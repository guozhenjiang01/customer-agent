# 智能客服 Agent · 本地学习项目

使用 Java 17、Spring Boot 3.4.5、Spring AI 1.0.0 和原生网页，逐步学习智能客服的工程实现。服务与数据在本地，模型通过 API 调用。当前会话仍保存在内存，重启后清空。

学习主线与第一课见 [迭代路线与面试练习](docs/learning-roadmap.md)。每轮包含实现、验证和设计追问，重点建设 RAG、工具调用、会话管理与评测能力。

## 当前能力

- SSE 流式对话，最多保留最近 20 条消息（10 轮问答）。
- 默认调用豆包；尚未输出内容时失败，尝试 DeepSeek。
- 只有模型正常完成且答案非空，才将本轮问答保存到历史；中断的半截回答不保存。
- 7 个不依赖外部模型的 Service 层测试。

当前尚未实现知识库、订单查询工具、人工工单、身份鉴权或生产级运行治理。

## 本地运行

准备 JDK 17+ 和 Maven。应用自动读取启动工作目录下的 `.env.properties`。在项目根目录创建此文件，填入以下两项。该文件由 Git 忽略，系统环境变量优先。

```properties
DEEPSEEK_API_KEY=你的DeepSeek密钥
DOUBAO_API_KEY=你的豆包密钥
```

如需指定豆包模型，在同一文件添加 `DOUBAO_MODEL`。修改后重启。

```bash
mvn test
mvn package
java -jar target/customer-agent-0.0.1-SNAPSHOT.jar
```

启动后自行访问 `http://localhost:8080`。本机 Maven 如不在 PATH，可使用 `/opt/homebrew/bin/mvn`。

### 用页面测试

服务启动后，浏览器打开 `http://localhost:8080`，可以按下面顺序手工验证：

1. 输入“我叫小林”，观察回答是否逐段显示，完成后右上角上下文变为 2 条。
2. 再问“我叫什么？”，检查回答是否使用了上一轮信息，完成后上下文变为 4 条。
3. 等回答结束后点击“重置会话”，检查页面清空、上下文归零。

以上条数以两轮模型调用都成功完成为前提。页面使用真实模型，需要有效密钥；模拟“输出一半突然失败”等场景使用自动化测试，能够稳定复现。页面代码在 `src/main/resources/static/index.html`，不需要单独启动前端服务。

DeepSeek 默认模型为 `deepseek-chat`，支持 `DEEPSEEK_MODEL`、`DEEPSEEK_BASE_URL` 覆盖；豆包支持 `DOUBAO_MODEL`、`DOUBAO_BASE_URL` 覆盖，聊天路径配置为 `/chat/completions`。模型是否可用以自己的供应商账号为准。

`LLM_API_KEY` 仅作为 DeepSeek 密钥的兼容变量；旧版说明中的 `LLM_BASE_URL`、`LLM_MODEL` 不再对应当前配置。`.env` 不会被本应用自动加载，需要终端导出变量或在 IDE 运行配置中设置。

源码不再提供默认密钥。曾写入文件的密钥需要在供应商后台轮换，删除文件内容不能让旧密钥失效。

### 在 IDEA 中启动

将 Working directory 设为项目根目录即可加载本地配置。也可以在 **Run → Edit Configurations → 当前应用 → Environment variables** 中分别设置 `DEEPSEEK_API_KEY`、`DOUBAO_API_KEY` 和账号实际可用的 `DOUBAO_MODEL`，然后重新启动应用。

终端执行 `export` 不会自动更新已运行的 IDEA 的环境；启动应用的进程必须能读取这些变量。

密钥为空或仍是 `${...}` 占位符时，应用现在会在启动阶段明确报出缺少哪个变量，不会继续向供应商发送无效配置。这个检查只验证配置存在；密钥真实有效性由供应商判断。如果日志出现 `httpStatus=401`，说明供应商未接受当前认证信息，需要检查对应账号的密钥，并在修改后重启。

### 本地日志

日志同时输出到控制台和 `logs/customer-agent.log`，包含异常堆栈。相对路径以启动工作目录为准；IDEA 的 Run Configuration 中将 Working directory 设为项目根目录。

修改配置后，需要重新启动服务，再复现聊天错误，新的日志才会写入文件；此前仅在 IDEA 控制台中的历史输出不会补写。

单个日志文件达到 10MB 后滚动归档，归档最多保留 7 天、总量上限 100MB。`logs/`（包括压缩归档）已被 Git 忽略。可通过环境变量 `CUSTOMER_AGENT_LOG_FILE` 指定其他日志路径；如指定项目内其他目录，需要自行加入忽略规则。

## 第一课：无需密钥验证失败处理

```bash
mvn -Dtest=ChatServiceTest test
```

测试使用假模型，不发起供应商请求。尝试解释：为什么错误提示发送完毕，也会触发 `doOnComplete`？为什么这个信号不能直接作为保存成功问答的依据？详见 [第一课](docs/learning-roadmap.md#第一课一轮回答什么时候可以进入历史)。

## 代码入口

```text
src/main/java/com/example/agent/
├── AgentApplication.java
├── config/AiConfig.java          两个供应商的 ChatClient
├── config/LlmProperties.java     app.llm 配置绑定
├── model/ChatRequest.java        sessionId + message
├── memory/SessionStore.java      内存滑动窗口
├── service/ChatService.java      上下文、流式调用、回退与历史写入
└── web/ChatController.java       SSE、调试与重置接口
src/main/resources/static/index.html   对话网页
src/test/java/com/example/agent/service/ChatServiceTest.java
```

`api.http` 包含手工请求示例；`GET /api/chat/{sessionId}/debug` 查看消息条数，`DELETE /api/chat/{sessionId}` 重置会话。

## 下一小步

把正常结束、失败、取消做成明确的 SSE 事件，并打通浏览器断连到模型订阅的取消传播。当前 Service 的取消测试不等于已经验证 HTTP 断连取消；同一会话并发、超时和会话清理也仍需补齐。

应用目前会记录对话正文与模型片段。现阶段使用虚构客服数据；后续迭代加入脱敏和按需调试开关。
