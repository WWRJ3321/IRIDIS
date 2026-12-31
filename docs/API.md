# 本地 API

在 App 的 **设置 › API 服务** 中开启。默认只监听 `127.0.0.1:8686`；开启「允许局域网访问」后监听所有网卡，且强制使用 API Key。

Base URL：`http://127.0.0.1:8686/v1`（局域网地址在 API 页面显示）

## OpenAI 兼容

### `GET /v1/models`
列出手机上已安装的模型，`id` 为文件名。`GET /v1/models/{id}` 返回单个模型（不存在为 404）。

### `POST /v1/chat/completions`
| 字段 | 说明 |
|------|------|
| `model` | 先在所有已安装模型中精确匹配完整文件名，再匹配显示名（忽略大小写），最后匹配去掉扩展名的文件名。`"default"` 或省略 = 当前已加载的模型（未加载则加载上次使用的模型）。名称不匹配任何已安装模型时**使用当前已加载的模型**（兼容写死 `gpt-4o-mini` 等名字的客户端），只有在没有已加载模型时才返回 404。指定另一个模型会切换 App 当前模型；若此时引擎正在生成（App 内对话或其他请求），返回 503 而不会打断它 |
| `messages` | `system` / `developer` / `user` / `assistant`；`content` 可为字符串或包含文本与图片的 part 数组。带 `tools` 时还接受 `tool` / `function` 角色和带 `tool_calls` 的 `assistant` 消息（见下文「工具调用」） |
| `stream` | `true` 时返回 SSE |
| `stream_options.include_usage` | 流式结束前附带 usage |
| `temperature` `top_p` `top_k` `min_p` `repeat_penalty` | 采样参数，未提供时使用 App 设置 |
| `presence_penalty` `frequency_penalty` `seed` | 采样参数，未提供时使用 App 设置 |
| `max_tokens` / `max_completion_tokens` | 最大生成长度 |
| `stop` | 字符串或字符串数组（最多 16 个）；命中即停止生成，返回内容不含停止串，`finish_reason` 为 `stop`。提前停止时 `usage` 为估算值（`prompt_tokens` 为 0） |
| `enable_thinking` / `think` | `false` 关闭推理模型的思考过程 |
| `tools` / `tool_choice` | OpenAI 格式的工具调用（4.0.0 Beta4 起），见下文「工具调用」 |

推理模型的思考内容在 `reasoning_content` 字段返回（与 DeepSeek API 一致），正文在 `content`。`stop` 只作用于正文。

不支持的字段会被忽略：`n`（始终 1 个结果）、`response_format`、`logprobs`、`parallel_tool_calls`。不带 `tools`（或 `tool_choice` 为 `"none"`）时 `tool` 角色消息仍会被丢弃，行为与之前完全相同。图片格式和大小见下文。

流式响应为 SSE：首个 chunk 为 `delta.role`，随后每个 chunk 一个 `delta.content` / `delta.reasoning_content`，最后一个 chunk 带 `finish_reason`（`stop` / `length`；工具调用为 `tool_calls`），可选 usage chunk，最后 `data: [DONE]`。生成中途出错时发送一条 `data: {"error":{...}}` 后接 `data: [DONE]`。

```bash
curl http://127.0.0.1:8686/v1/chat/completions \
  -H "Authorization: Bearer $KEY" -H "Content-Type: application/json" \
  -d '{"stream":true,"messages":[{"role":"user","content":"用一句话介绍你自己"}]}'
```

```python
from openai import OpenAI
client = OpenAI(base_url="http://192.168.1.23:8686/v1", api_key="sk-iris-...")
for chunk in client.chat.completions.create(
        model="default", stream=True,
        messages=[{"role": "user", "content": "你好"}]):
    print(chunk.choices[0].delta.content or "", end="")
```

### 工具调用（`tools`，4.0.0 Beta4 起）

与 OpenAI Chat Completions 的 function calling 格式相同，可直接用于 OpenAI SDK、LangChain、各类 Agent 客户端。

**请求**
- `tools`：`[{"type":"function","function":{"name":"…","description":"…","parameters":{JSON Schema}}}]`。名字须为字母/数字/`_`/`-`/`.`（以字母或 `_` 开头，≤64 字符），无效条目会被跳过；一个有效函数都没有时等同于没带 `tools`。
- `tool_choice`：`"auto"`（默认）/ `"none"`（完全忽略 `tools`，走与不带 `tools` 相同的老路径）/ `"required"`（提示模型必须调用）/ `{"type":"function","function":{"name":"…"}}`（提示模型必须调用该函数；名字不在 `tools` 里返回 400）。`"required"` 和指定函数只是写进提示词：模型仍没有调用时，按普通文本回复返回，不报错。
- 历史消息：`assistant` 消息的 `tool_calls`（`content` 可为 `null`）会按 `<tool_call>{"name":…,"arguments":…}</tool_call>` 写回对话；`tool` 消息（`tool_call_id` + `content`）和旧版 `function` 消息作为工具结果，以 `<tool_response>…</tool_response>` 交给模型（连续多条合成一轮）。

**提示词**：App 里的 GGUF（llama.cpp）走 `llama_chat_apply_template`（非 jinja），无法把 `tools` 传给模型自带模板，所以所有引擎（llama.cpp / LiteRT / MNN / GenieX）统一在 system 消息末尾附加一段通用说明（Qwen / Hermes 写法：`<tools>` 里列出函数 JSON，要求用 `<tool_call>` 回答）。没有 system 消息时新增一条；App 的默认系统提示照常在前。

**响应（非流式）**：读出至少一个合法调用时：
```json
{"choices":[{"index":0,"message":{"role":"assistant","content":null,
  "tool_calls":[{"id":"call_…","type":"function","function":{"name":"get_weather","arguments":"{\"city\":\"北京\"}"}}]},
  "finish_reason":"tool_calls"}], "usage":{…}}
```
`content` 为调用之外的正文（没有则为 `null`），推理模型的思考仍在 `reasoning_content`。输出用 App 智能体的工具调用解析器读取（兼容 `<tool_call>`、```` ```tool ````、Gemma / GLM / Qwen3-Coder / LFM 等写法），但只认 `tools` 里声明的函数名（大小写不同也认，不做别名和模糊改名）；名字不在 `tools` 里的调用被忽略；一个合法调用都没有时按普通文本原样返回（`finish_reason` 为 `stop` / `length`）。一次回复里可有多个调用。模型自己编造 `<tool_response>` 时在那里停止生成。

**响应（流式）**：正文照常逐块发送；一旦出现可能是调用的开头（`<tool_call>`、```` ```tool ````、回复以 `{` 开头等）就先扣住后面的文字，生成结束后：读出调用则每个调用发一个 `delta.tool_calls`（带 `index`、`id`、`type`、完整的 `function.name` / `function.arguments`），再发 `finish_reason: "tool_calls"`；没读出调用则把扣住的文字作为 `delta.content` 补发，结尾与普通流式一致。

```python
from openai import OpenAI
client = OpenAI(base_url="http://127.0.0.1:8686/v1", api_key="sk-iris-...")
tools = [{"type": "function", "function": {"name": "get_weather", "description": "查天气",
          "parameters": {"type": "object", "properties": {"city": {"type": "string"}}, "required": ["city"]}}}]
msgs = [{"role": "user", "content": "北京天气怎么样？"}]
r = client.chat.completions.create(model="default", messages=msgs, tools=tools)
call = r.choices[0].message.tool_calls[0]
msgs += [r.choices[0].message, {"role": "tool", "tool_call_id": call.id, "content": "晴，3°C"}]
print(client.chat.completions.create(model="default", messages=msgs, tools=tools).choices[0].message.content)
```

说明：工具调用的效果取决于模型本身（建议用 Qwen3 / Qwen2.5 Instruct、Gemma、GLM 等训练过工具调用的模型，小模型可能不按格式回答）；只在 `/v1/chat/completions` 提供，Ollama 的 `/api/chat` 暂不支持 `tools`（照旧忽略）。

## Ollama 兼容
- `GET /api/tags`
- `POST /api/chat`（默认 NDJSON 流式；`"stream": false` 返回单个对象；`options` 中可传采样参数，`num_predict` 为最大长度，`stop` / `seed` 同上）
- `/api/*` 的错误为 Ollama 格式：`{"error": "..."}`。
- 不提供 `/api/generate`、`/api/show`、`/api/version`、`/api/embeddings`。

## 其他
- `GET /health` —— 无需鉴权，返回当前加载的模型。
- 所有响应带 CORS 头，预检（OPTIONS）会放行请求声明的请求头。**浏览器 / 浏览器插件发起的请求（带 `Origin` 头）必须设置 API Key**，未设置时返回 403。
- 生成请求与 App 内对话共用一个模型并**排队执行**，不会互相打断；排队期间请求保持等待（不会返回 429）。
- 客户端断开连接（超时、取消、Ctrl-C）会立即取消该请求——无论正在排队还是正在生成，不会继续占用模型。请求发出后不要半关闭（shutdown write）连接，否则会被视为断开。
- 每个连接只处理一个请求（`Connection: close`）；请求体须带 `Content-Length`（不支持 chunked 上传，返回 411），上限 16 MiB（413）；支持 `Expect: 100-continue`。流式响应以关闭连接结束。
- 同时最多处理 8 个连接，超出的连接会等待空位。

## 错误
```json
{"error": {"message": "...", "type": "invalid_request_error"}}
```
| 状态码 | 场景 |
|--------|------|
| 400 | 请求体不是 JSON / 缺少 messages / 不支持的内容格式或模型不支持视觉输入 |
| 401 | API Key 错误或缺失 |
| 403 | 未设置 API Key 时来自浏览器（带 `Origin`）的请求 |
| 404 | 未知路径；或指定的模型不存在且当前没有已加载的模型 |
| 405 | 路径存在但方法不对（如 `GET /v1/chat/completions`） |
| 409 | 引擎取消了本次生成，已收到的片段不完整 |
| 411 / 413 | chunked 请求体 / 请求体超过 16 MiB 或图片超过 10 MiB |
| 502 | 推理模型只输出了思考、没有正文（已自动关闭思考重试一次） |
| 503 | 没有可用模型或模型加载失败；或要切换模型但引擎正忙 |
| 500 | 生成失败（`type` 为 `server_error`） |

## 多模态与中断处理

- OpenAI 聊天请求可在用户消息中使用 `image_url`，其中 `url` 可为图片的 Base64 数据 URI 或 HTTP(S) 地址。Ollama 可在 `images` 里传 Base64 字符串。只保留最近一条带图用户消息的图片，每条消息最多 4 张，每张解码后最多 10 MiB，支持 PNG、JPEG、WebP、GIF 和 BMP。整个请求体仍受 16 MiB 限制，Base64 编码后的字节也计入。
- 视觉输入需要该模型与当前后端支持看图，例如带匹配投影文件的 GGUF。远程图片由设备联网读取。`/v1/images/generations`、`/v1/audio/speech` 和 `/v1/audio/transcriptions` 还需要相应的组件和模型。
- 正常停止和达到长度上限分别返回 `stop` 与 `length`。取消或引擎失败时，若响应头还未发送，分别返回 HTTP 409 或 500。非流式请求等待超过 8 秒后可能已发送 200 响应头及保活空格，此时须检查 JSON 中的 `error`。
- 流式生成中断时，OpenAI 客户端会收到错误事件和 `[DONE]`，Ollama 客户端会收到含字符串 `error` 的一行。不要把中断前收到的文字当作完整结果。
