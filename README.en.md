<p align="center"><a href="README.md">中文</a> | <b>English</b></p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/icon-dark.png">
    <img src="docs/assets/icon-light.png" alt="IRIDIS logo" width="112">
  </picture>
</p>

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/assets/wordmark-dark.svg">
    <img src="docs/assets/wordmark-light.svg" alt="IRIDIS" width="320">
  </picture>
</p>

<p align="center">
  <b>All-in-one on-device AI for Android</b><br/>
  Offline · Private · Open source
</p>

<p align="center">
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><b>Download APK</b></a> ·
  <a href="docs/BUILD.md">Build</a> ·
  <a href="docs/API.md">API</a> ·
  <a href="docs/ARCHITECTURE.md">Architecture</a> ·
  <a href="CHANGELOG.md">Changelog</a> ·
  <a href="docs/STORY.md">Story</a> ·
  <a href="#community">Community</a>
</p>

<p align="center">
  <img alt="Android 12+" src="https://img.shields.io/badge/Android-12%2B%20arm64-3DDC84?logo=android&logoColor=white"/>
  <a href="LICENSE"><img alt="License" src="https://img.shields.io/badge/license-Apache--2.0-blue"/></a>
  <a href="https://github.com/WWRJ3321/IRIDIS/releases/latest"><img alt="Version" src="https://img.shields.io/github/v/release/WWRJ3321/IRIDIS?label=version&color=5660F0"/></a>
</p>

<p align="center"><img src="docs/assets/cover-en.webp" alt="IRIDIS, all-in-one on-device AI for Android" width="720"></p>

---

## Highlights

| Feature | Details |
|:--|:--|
| **Four inference engines** | llama.cpp · MNN · LiteRT-LM · GenieX (GGUF on Qualcomm NPU), plus a bundled Hexagon runtime; picks the fastest of CPU / GPU / NPU per device |
| **Fully offline** | Inference, voice, image generation and history stay on the phone; works in airplane mode |
| **Agent** | Read and write files, web search and page reading, local image generation, calculator, remote MCP tools, undoable changes; GUI agent (beta) can operate your phone |
| **AI Toolbox & floating bubble** | Sidebar toolbox: image generation, floating bubble, text-to-speech, speech-to-text, file finder; the bubble translates the screen, reads it or asks AI over any app; a Dynamic Island shows download, image and model-loading progress |
| **Local image generation** | GPU / CPU (stable-diffusion.cpp): SD1.5, SDXL, SD3.5, FLUX.1 and more, with automatic file detection on import; Snapdragon NPU: SD1.5 and Anima packages. LoRA, live preview, keeps running in the background |
| **Character cards** | Import / export SillyTavern V2/V3 cards (PNG / JSON / CHARX), switchable greetings, keyword-triggered lorebooks, per-card model and voice |
| **Memory & knowledge base** | Long-term memory; local document retrieval (folders, edits, pasted text, large files and GBK encoding); editable messages and multi-version regeneration |
| **Local voice & translation** | Offline speech recognition (live dictation) and TTS (or system TTS), hands-free voice chat; local translation (current model or Bergamot offline packs) |
| **Model downloads** | Curated list, online GGUF search, auto source selection (ModelScope / hf-mirror / Hugging Face), import from file; GGUF + mmproj for vision |
| **LAN API** | OpenAI / Ollama compatible; your phone is the model server |
| **Tuned for phones** | KV cache reuse, thermal throttling and overheat stop, idle unload, automatic fallbacks on low-memory devices |
| **More** | Drag-to-arrange home layout, Liquid Glass style, home-screen widget, 7 UI languages, chat text size, settings export / import, HTML / Three.js preview, history trash, storage cleanup |

## Quick start

1. Install the APK from [Releases](https://github.com/WWRJ3321/IRIDIS/releases/latest)
2. Model menu › "Models & loading" › "Download models": pick from the list, search GGUF online, or import a file
3. Start chatting; turn on "Agent" for tools, and find the rest in the sidebar's "AI Toolbox"

**Requirements**: Android 12+, arm64; Snapdragon 8 Gen 1 or newer recommended; 12 GB RAM recommended for models above 4B. The floating bubble needs the "display over other apps" permission; screen reading needs the IRIDIS accessibility service.

> [!NOTE]
> Upgrading from IRIS LocalAI: since 2.1.0 the package name is `com.iridis`, so it cannot install over the old app. Export a backup in the old version, then import it in Settings › Storage › Backup & restore.

## Engines

| Engine | Format | Hardware |
|---|---|---|
| llama.cpp | `.gguf` (with mmproj for vision) | CPU · GPU (OpenCL) · NPU (bundled Hexagon runtime, beta) |
| GenieX | `.gguf` | Qualcomm NPU (runtime downloaded in app) |
| MNN-LLM | MNN model folder | CPU · GPU (OpenCL) |
| LiteRT-LM | `.litertlm` | GPU · Qualcomm NPU |

- LiteRT on NPU needs a Snapdragon 8-series chip and the QNN runtime, downloaded in app after accepting Qualcomm's license.
- GGUF on NPU: GenieX first when present; otherwise the bundled llama.cpp Hexagon runtime (HTP v73+, i.e. Snapdragon 8 Gen 2 and newer), unpacked on first use; falls back to GPU / CPU if both fail. Not verified on every device.
- Q1_0 / Q2_0 low-bit GGUF (e.g. PrismML Bonsai) runs on CPU / GPU only; PrismML-only PQ2_0 / PTQ1_0 are not supported and the app suggests Q2_0 instead.

## Local API

Enable in Settings › API server. Listens on localhost by default; LAN access must be turned on manually and requires an API key.

```bash
curl http://127.0.0.1:8686/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{"messages":[{"role":"user","content":"Hello"}]}'
```

## Privacy

Chats, memory and files stay on the device, and cloud backup is disabled. The app goes online only to download models / voice packs / translation packs / runtimes (sources are speed-tested first), for agent web search or page reading, for remote MCP servers you add, and when the API is enabled.

## Build

```bash
sh scripts/fetch-deps.sh
cp local.properties.example local.properties   # set sdk.dir / ndk.path
./gradlew assembleFullRelease                  # llama.cpp only: assembleLiteRelease
```

JDK 17 · Android SDK 36 · NDK r30 (full flavour, to match the prebuilt MNN; lite builds with r27c+) · CMake. See [docs/BUILD.md](docs/BUILD.md).

## Community

QQ group "WWRJ的小窝": **1106294553**, for bug reports, ideas and chat. Or open a [GitHub Issue](https://github.com/WWRJ3321/IRIDIS/issues).

## Official downloads

The official IRIDIS app is published free only on [GitHub Releases](https://github.com/WWRJ3321/IRIDIS/releases) and in the QQ group. If you paid for it elsewhere, it did not come from us; ask for a refund.

## License

[Apache-2.0](LICENSE). Third-party components: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md). The QNN runtime is proprietary Qualcomm software and is not distributed with the source; all code built into the app is under permissive licenses (MIT / Apache-2.0 / BSD / MPL-2.0) with no non-commercial code (Local Dream code was removed in 2.6.12); a few non-commercial voice and image packs offered by earlier versions have been delisted, and all releases before 2.6.12 have been removed; please use the latest version. See the third-party notices. The IRIDIS name and logo are not licensed under Apache-2.0 (see [NOTICE](NOTICE)); forks must not present themselves as the official app.

> AI output can be wrong; do not rely on it for medical, legal or financial decisions. The agent can go online and change workspace files, and the GUI agent and screen reading can read or operate the screen; enable them only for content you trust.

UI languages: 简体中文, 繁體中文, English, 日本語, Deutsch, Español, हिन्दी.
