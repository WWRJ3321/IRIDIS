# 收捐款 / 商用前检查清单（2026-12-01 审计）

## 现状结论
- 编进 APK 的代码全部是宽松许可（MIT / Apache-2.0 / BSD / Zlib）加 MPL-2.0（bergamot）。Local Dream（CC BY-NC）代码 2.6.12 起已移除，prebuilt 库中无其字符串。
- 仍有非商用残留：Anything V5 NPU 包（xororz/sd-qnn，CC BY-NC 转换包）已下架，但已装用户仍可用（ImageCatalog.LEGACY_IDS）；三个非商用语音包（Matcha baker、ZipVoice、Piper xiao_ya）3.2.3 vc330 起已从代码中彻底移除，旧文件启动时删除；assets/licenses/cc-by-nc-4.0-local-dream.txt 仍随包。

## 只收捐款（自愿、不解锁功能）
1. 【已做 12-01】README / README.en 许可证段删掉过期说法「生图原生库部分源自 Local Dream」「部分可选语音模型仅限非商业」→ 改为「已下架的旧包」。
2. 【已做 12-01】THIRD_PARTY_NOTICES 补漏：stable-diffusion.cpp（MIT，libiris_sd.so / libiris_upscale.so）、Real-ESRGAN x4plus anime 6B（BSD-3）、FLUX.2 Klein 4B、Z-Image Turbo、Qwen3-4B 文本编码器（Apache-2.0）；assets/licenses 与关于页同步。
3. 捐款入口：关于页 + README + .github/FUNDING.yml，文案写明「自愿打赏，不解锁任何功能」。

## 收费 / Pro / 广告
4. 彻底移除非商用残留：Anything V5 旧包路径、CC BY-NC 许可文件（或只在开源版保留）。
5. MPL-2.0：bergamot 修改过的文件即使在闭源 Pro 中也须公开源码（保留 scripts/build-bergamot.sh 公开）。
6. Apache-2.0 组件（MNN、Mika 等）：保留 NOTICE 与修改标注。
7. Qualcomm QNN / GenieX 运行库：专有许可，用户同意后自行下载；商业分发前核对 Qualcomm 条款。
8. SD1.5 / OpenRAIL-M：可商用，但须在用户协议里转达使用限制。
9. Pro 若打包模型：只选 Apache/MIT（Qwen3、Hy-MT3、FLUX.2 Klein 4B）；避开 FLUX.2 Klein 9B（非商用）、LFM（营收上限）等。Gemma 可商用但须遵守其使用政策。
10. CONTRIBUTING 加 DCO / 贡献授权说明，外部贡献可用于 Pro 更清楚。
11. 非代码：IRIDIS 商标、软著；国内商店上架需 App 备案、隐私政策、用户协议；Google Play 内数字功能与打赏须走 Play 结算。
