<p align="center"><a href="README.md">中文</a> | <b>English</b></p>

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

<h3 align="center">All-in-one on-device AI for Android</h3>

<p align="center">Chat, agents, images, voice and translation, all running on your phone<br/><sub>Works offline　·　Stays on your phone　·　Free and open source</sub></p>

<p align="center">
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><img alt="Download APK" src="https://img.shields.io/badge/Download-APK-111114?style=for-the-badge&logo=android&logoColor=white"/></a>
  <a href="https://wwrj3321.github.io/iridis-site/"><img alt="Website" src="https://img.shields.io/badge/Website-wwrj3321.github.io%2Firidis--site-6A62F7?style=for-the-badge"/></a>
</p>

<p align="center">
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><b>Download APK</b></a> ·
  <a href="https://wwrj3321.github.io/iridis-site/"><b>Website</b></a> ·
  <a href="docs/BUILD.md">Build</a> ·
  <a href="docs/API.md">API</a> ·
  <a href="docs/ARCHITECTURE.md">Architecture</a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="docs/STORY.md">Story</a> ·
  <a href="#community">QQ group</a>
</p>

<p align="center">
  <img alt="Android 12+" src="https://img.shields.io/badge/Android-12%2B%20arm64-3DDC84?logo=android&logoColor=white"/>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue"/></a>
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><img alt="Version" src="https://img.shields.io/github/v/release/WWRJ3321/IRIDIS?label=version&color=5660F0"/></a>
  <a href="#community"><img alt="QQ group" src="https://img.shields.io/badge/QQ%20group-1106294553-12B7F5?logo=tencentqq&logoColor=white"/></a>
</p>

## Features

<table>
  <tr>
    <td width="50%" valign="top"><b>Agent</b><br/><sub>Reads and writes files, searches the web, calls MCP tools; every change can be undone</sub></td>
    <td width="50%" valign="top"><b>Floating bubble</b><br/><sub>Translate the screen, read it, or ask AI inside any app</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><b>Local images</b><br/><sub>SD1.5, SDXL, SD3.5, FLUX, with LoRA and live preview</sub></td>
    <td width="50%" valign="top"><b>Four engines</b><br/><sub>llama.cpp, MNN, LiteRT-LM, GenieX; CPU / GPU / NPU picked per device</sub></td>
  </tr>
  <tr>
    <td width="50%" valign="top"><b>LAN API</b><br/><sub>Turn your phone into a model server, OpenAI / Ollama compatible</sub></td>
    <td width="50%" valign="top"><b>Voice & translation</b><br/><sub>Speak, listen and translate, offline too</sub></td>
  </tr>
</table>

**Also**

- **Character cards**: import SillyTavern V2 / V3 cards with lorebooks, and pick a model and voice for each
- **Memory & knowledge base**: remembers what you like and can quote your documents, all on the phone
- **Model downloads**: curated list and online search, the fastest download source picked for you, or import a file
- **Tuned for phones**: slows down when hot, frees memory when idle
- **More**: drag-to-arrange home, home-screen widget, 6 UI languages, settings export / import, history trash

## Quick start

1. Install the APK from [Releases](https://github.com/WWRJ3321/IRIDIS/releases/latest)
2. Model menu › "Models & loading" › "Download models": pick from the list, search GGUF online, or import a file
3. Start chatting; turn on "Agent" for tools, and find the rest in the sidebar's "AI Toolbox"

**Requirements**: Android 12+, arm64; Snapdragon 8 Gen 1 or newer recommended; 12 GB RAM recommended for models above 4B. The floating bubble needs the "display over other apps" permission; screen reading needs the IRIDIS accessibility service.

> [!NOTE]
> Upgrading from IRIS LocalAI: since 2.1.0 the package name is `com.iridis`, so it cannot install over the old app. Export a backup in the old version, then import it in Settings › Storage › Backup & restore.

<details>
<summary><b>Engine and hardware details</b></summary>

| Engine | Format | Hardware |
|---|---|---|
| llama.cpp | `.gguf` (with mmproj for vision) | CPU · GPU (OpenCL) · NPU (bundled Hexagon runtime, beta) |
| GenieX | `.gguf` | Qualcomm NPU (runtime downloaded in app) |
| MNN-LLM | MNN model folder | CPU · GPU (OpenCL) |
| LiteRT-LM | `.litertlm` | GPU · Qualcomm NPU |

- LiteRT on NPU needs a Snapdragon 8-series chip and the QNN runtime, downloaded in app after accepting Qualcomm's license.
- GGUF on NPU: GenieX first when present; otherwise the bundled llama.cpp Hexagon runtime (HTP v73+, i.e. Snapdragon 8 Gen 2 and newer), unpacked on first use; falls back to GPU / CPU if both fail. Not verified on every device.
- Q1_0 / Q2_0 low-bit GGUF (e.g. PrismML Bonsai) runs on CPU / GPU only; PrismML-only PQ2_0 / PTQ1_0 are not supported and the app suggests Q2_0 instead.

</details>

## Local API

Enable in Settings › API server. Only this phone can use it by default; to let computers on your network call it, turn LAN access on and set an API key.

```bash
curl http://127.0.0.1:8686/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"messages":[{"role":"user","content":"Hello"}]}'
```

## Privacy

Chats, memory and files stay on the device, and cloud backup is disabled. The app goes online only to download models / voice packs / translation packs / runtimes (sources are speed-tested first), for agent web search or page reading, for remote MCP servers you add, and when the API is enabled.

## Build

```bash
NDK=/path/to/ndk-r30 sh scripts/fetch-deps.sh
cp local.properties.example local.properties   # set sdk.dir / ndk.path
./gradlew assembleFullRelease                  # llama.cpp only: assembleLiteRelease
```

JDK 17 · Android SDK 36 · NDK r30 (full flavour, to match the MNN build; lite builds with r27c+) · CMake. See [docs/BUILD.md](docs/BUILD.md).

## Story

Why IRIDIS exists, where the name and logo come from, and the versions along the way: [The IRIDIS story](docs/STORY.md).

## Community

QQ group "WWRJ的小窝": **1106294553**, for bug reports, ideas and chat. Or open a [GitHub Issue](https://github.com/WWRJ3321/IRIDIS/issues).

## Official downloads

The official IRIDIS app is published free only on [GitHub Releases](https://github.com/WWRJ3321/IRIDIS/releases) and in the QQ group. If you paid for it elsewhere, it did not come from us; ask for a refund.

## Star history

[![Star History Chart](https://api.star-history.com/svg?repos=WWRJ3321/IRIDIS&type=Date)](https://www.star-history.com/#WWRJ3321/IRIDIS&Date)

## License

[Apache-2.0](LICENSE). Third-party components: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The QNN runtime is proprietary Qualcomm software and is not distributed with the source; all code built into the app is under permissive licenses (MIT / Apache-2.0 / BSD / MPL-2.0) with no non-commercial code (Local Dream code was removed in 2.6.12); the MobiInfer engine (SJTU IPADS, Apache-2.0 with commercial terms) is not shipped with the app: on Snapdragon 8 Elite and newer it is downloaded from its official release at first use, and commercial use needs a separate agreement with its authors; a few non-commercial voice and image packs offered by earlier versions have been delisted, and all releases before 2.6.12 have been removed; please use the latest version. See the third-party notices. The IRIDIS name and logo are not licensed under Apache-2.0 (see [NOTICE](NOTICE)); forks must not present themselves as the official app.

> AI output can be wrong; do not rely on it for medical, legal or financial decisions. The agent can go online and change workspace files, and the GUI agent and screen reading can read or operate the screen; enable them only for content you trust.

UI languages: 简体中文, 繁體中文, English, 日本語, Deutsch, Español.
