<p align="center"><b>中文</b> | <a href="README.en.md">English</a></p>

<p align="center">
  <a href="https://wwrj3321.github.io/iridis-site/"><picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icon-dark.png">
    <img src="docs/assets/icon-light.png" alt="IRIDIS" width="104">
  </picture></a>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/wordmark-dark.svg">
    <img src="docs/assets/wordmark-light.svg" alt="IRIDIS" width="300">
  </picture>
</p>

<h3 align="center">一站式安卓本地 AI</h3>

<p align="center">聊天、智能体、生图、语音、翻译，全在手机上跑<br/><sub>离线可用　·　数据不出手机　·　免费开源</sub></p>

<p align="center">
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><img alt="下载 APK" src="https://img.shields.io/badge/%E4%B8%8B%E8%BD%BD-APK-111114?style=for-the-badge&logo=android&logoColor=white"/></a>
  <a href="https://wwrj3321.github.io/iridis-site/"><img alt="官网" src="https://img.shields.io/badge/%E5%AE%98%E7%BD%91-wwrj3321.github.io%2Firidis--site-6A62F7?style=for-the-badge"/></a>
</p>

<p align="center">
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><b>下载 APK</b></a> ·
  <a href="https://wwrj3321.github.io/iridis-site/"><b>官网</b></a> ·
  <a href="docs/BUILD.md">构建</a> ·
  <a href="docs/API.md">API</a> ·
  <a href="docs/ARCHITECTURE.md">架构</a> ·
  <a href="CHANGELOG.md">更新日志</a> ·
  <a href="docs/STORY.md">IRIDIS的故事</a> ·
  <a href="#交流">QQ 群</a>
</p>

<p align="center">
  <img alt="Android 12+" src="https://img.shields.io/badge/Android-12%2B%20arm64-3DDC84?logo=android&logoColor=white"/>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue"/></a>
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><img alt="Version" src="https://img.shields.io/github/v/release/WWRJ3321/IRIDIS?label=version&color=5660F0"/></a>
  <a href="#交流"><img alt="QQ 群" src="https://img.shields.io/badge/QQ%E7%BE%A4-1106294553-12B7F5?logo=tencentqq&logoColor=white"/></a>
</p>

## 功能

<table>
  <tr>
    <td width="50%" valign="top"><b>智能体</b><br/><sub>读写文件、联网搜索、调用 MCP 工具，每一处改动都能撤销</sub></td>
    <td width="50%" valign="top"><b>悬浮窗</b><br/><sub>在任何应用里翻译屏幕、识屏、随手问 AI</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><b>本地生图</b><br/><sub>SD1.5、SDXL、SD3.5、FLUX，可叠加 LoRA，实时预览</sub></td>
    <td width="50%" valign="top"><b>四套引擎</b><br/><sub>llama.cpp、MNN、LiteRT-LM、GenieX，CPU / GPU / NPU 按机型自动选</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><b>局域网 API</b><br/><sub>把手机变成模型服务器，兼容 OpenAI / Ollama</sub></td>
    <td width="50%" valign="top"><b>语音与翻译</b><br/><sub>说、听、译，断网也能用</sub></td>
  </tr>
</table>

**还有**

- **角色卡**：导入 SillyTavern V2 / V3 角色卡，含世界书，可绑定模型和音色
- **记忆与知识库**：记住你的偏好，能引用你的文档，都存在本机
- **模型下载**：推荐列表、在线搜索，自动挑最快的下载源；也能从文件导入
- **为手机调校**：发热会自动降速，不用时自动释放内存
- **更多**：主页可拖动排列、桌面小组件、6 种界面语言、设置导出 / 导入、历史回收站

## 快速开始

1. 从 [Releases](https://github.com/WWRJ3321/IRIDIS/releases/latest) 安装 APK
2. 首页模型菜单 ›「模型与加载」›「下载模型」：从推荐列表下载、在线搜索 GGUF，或从文件导入
3. 开聊；需要工具时打开「智能体」，其余功能在侧栏「AI 工具箱」

**要求**：Android 12+、arm64，建议骁龙 8 Gen 1 及以上；4B 以上模型建议 12 GB 内存。悬浮窗需「显示在其他应用上层」权限，识屏需开 IRIDIS 无障碍。

> [!NOTE]
> 从 IRIS LocalAI 升级：2.1.0 起包名改为 `com.iridis`，不能覆盖安装。先在旧版导出备份，装新版后在 设置 › 存储 › 备份与恢复 导入。

<details>
<summary><b>引擎与硬件细节</b></summary>

| 引擎 | 格式 | 硬件 |
|---|---|---|
| llama.cpp | `.gguf`（可配 mmproj 看图） | CPU · GPU (OpenCL) · NPU（内置 Hexagon 运行库，测试） |
| GenieX | `.gguf` | 高通 NPU（App 内下载运行库） |
| MNN-LLM | MNN 模型文件夹 | CPU · GPU (OpenCL) |
| LiteRT-LM | `.litertlm` | GPU · 高通 NPU |

- LiteRT 的 NPU 需骁龙 8 系芯片，并在 App 内同意高通许可后下载 QNN 运行库。
- GGUF 走 NPU：有 GenieX 时先用 GenieX，失败或没有时用 APK 内置的 llama.cpp Hexagon 运行库（HTP v73 及以上，即骁龙 8 Gen 2 起），首次使用自动解压；仍失败则回退 GPU / CPU。均未在所有机型上验证。
- Q1_0 / Q2_0 低比特 GGUF（如 PrismML Bonsai）只走 CPU / GPU；PrismML 专用的 PQ2_0 / PTQ1_0 不支持，会提示改下 Q2_0。

</details>

## 本地 API

设置 › API 服务 中开启。默认只给本机用；要让局域网里的电脑调用，须手动打开并设置 API Key。

```bash
curl http://127.0.0.1:8686/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"messages":[{"role":"user","content":"你好"}]}'
```

## 隐私

对话、记忆和文件只存于本机，禁止云备份。仅在这些情况下联网：下载模型 / 语音包 / 翻译包 / 运行库（下载前会对下载源测速）、智能体联网搜索或读网页、使用你添加的远程 MCP 服务、开启 API。

## 构建

```bash
NDK=/path/to/ndk-r30 sh scripts/fetch-deps.sh
cp local.properties.example local.properties   # 填 sdk.dir / ndk.path
./gradlew assembleFullRelease                  # 仅 llama.cpp：assembleLiteRelease
```

JDK 17 · Android SDK 36 · NDK r30（full 版需与本地构建 MNN 一致；lite 版 r27c 起）· CMake。详见 [docs/BUILD.md](docs/BUILD.md)。

## 故事

为什么要做 IRIDIS、名字和标志从哪来、一路走来的版本：[IRIDIS的故事](docs/STORY.md)。

## 交流

QQ 群「WWRJ的小窝」：**1106294553**，反馈 bug、提建议、闲聊都欢迎，群里＠Q群管家 可查常见问题。也可以提 [GitHub Issue](https://github.com/WWRJ3321/IRIDIS/issues)。

## 官方渠道

IRIDIS 官方版只在 [GitHub Releases](https://github.com/WWRJ3321/IRIDIS/releases) 和 QQ 群免费发布。在其他平台花钱买到的不是官方渠道，请申请退款并举报。

## 星标历史

[![Star History Chart](https://api.star-history.com/svg?repos=WWRJ3321/IRIDIS&type=Date)](https://www.star-history.com/#WWRJ3321/IRIDIS&Date)

## 许可证

[Apache-2.0](LICENSE)。第三方组件见 [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)；QNN 运行库为高通专有软件，不随源码分发；编进 App 的代码均为宽松许可（MIT / Apache-2.0 / BSD / MPL-2.0），不含非商业许可代码（Local Dream 代码已于 2.6.12 移除）；MobiInfer 引擎（上海交通大学 IPADS，Apache-2.0 + 商用附加条款）不随 App 分发，仅在骁龙 8 Elite 及以上机型首次使用时从其官方 Release 下载，商用须与原作者另签协议；早期版本提供过几个仅限非商业的语音包和生图包，现已下架，2.6.12 之前的旧版本也已一并移除，请使用最新版，详见第三方声明。「IRIDIS」名称与标志不在 Apache-2.0 授权范围内（见 [NOTICE](NOTICE)），衍生版本请勿冒充官方。

> AI 输出可能出错，请勿用于医疗、法律、金融等重要决策。智能体可联网、改动工作区文件，GUI 智能体与识屏可读取或操作屏幕，请只对信任的内容开启。

界面语言：简体中文、繁體中文、English、日本語、Deutsch、Español。
