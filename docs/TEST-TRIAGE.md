# 单测清理记录（2026-12-01）

`./gradlew testFullDebugUnitTest` 以前编译不过（20 个文件 433 处错误），CI 因此（以及 MNN 链接错误、lint 41 个 error）一直红。本次处理：

- 删除只测已移除功能的用例（终端/run_command、定时任务/心跳、edit_file/move_file/delete_file、Termux、旧顶栏颜色等，均在 2.2.x 移除）；`chat/V215EdgeToEdgeTest.kt` 整个文件作废删除。
- 类迁包后补 import（engine.load、util.streaming、agent.tools.Calc）。
- JDK `com.sun.net.httpserver` 不在 Android 单测编译 classpath：新增 `testutil/MiniHttpServer.kt` 替代（McpV230Test、V256Test 使用；runtests.sh 已加入该文件）。
- `app/build.gradle.kts`：单测 workingDir = 仓库根（与 runtests.sh 一致，测试按 `app/src/main/...` 读源码/资源）。
- 结果：1643 个测试，0 失败，2 个 @Ignore（1 个原有，1 个疑似回归见下）。runtests.sh 687 全绿。

## 疑似回归（未改功能代码，待决定）

- `FilesLogicTest.systemFolderOrderFollowsReservedList`：2.3.2 起 `StorageLayout.RESERVED` 有 characters，但 `SystemFolder` 没有，文件页会把 IRIDIS/characters（角色卡）当普通文件夹，可改名/删除。

## 逐条处理（运行时失败的 51 个）

| 测试 | 类别 | 原因（引入版本/提交） | 改动 |
|---|---|---|---|
| agent.AgentAnswerTest.callInsideUnfinishedThinkingIsRun | A | 2.2.14 (f06d8f0) "no tool calls from thinking": callInOpenThink deprecated → always null; callEnd returns null inside open think | Renamed to callInsideUnfinishedThinkingIsNotRun; asserts callEnd/callInOpenThink null and no steps run |
| agent.GenerateImageToolTest.toolIsRegisteredInItsGroupAndOnByDefault | A | 2.6.8 (f1752c9) added list_tags to generate_image promptLine (prompt tag library) | Expected promptLine updated |
| agent.GuiAgentTest.accessibilityServiceDeclared | A | 3.0.0 Beta1 (8234a0a) added SYSTEM_ALERT_WINDOW for 悬浮窗 (floating window) | Removed the no-SYSTEM_ALERT_WINDOW assertion (comment left); service checks kept |
| agent.GuiAgentTest.loopAsksBeforeSensitiveTapAndStopsWhenDenied | A | 2.2.9 (a7e2f33) "sensitive confirm": denied tap is recorded DENIED and the model is told to try another way instead of stopping; old script fell back to repeated Back → loop guard ERROR | Script now finishes after the denial; expects DONE, 1 confirm, no device action, first step DENIED |
| agent.GuiAgentTest.loopStopsOnRepeatedNoOp | A | 2.2.9 (a7e2f33) LoopGuard.hint wording is "had no effect" (never "without effect" in current loop) | Expected hint substring updated |
| agent.PromptBudgetTest.onlyEnabledToolsAreListed | A | 2.7.0 Beta3 (a78b537) MemoryGate: memory tool listed iff memory switch on, ignoring its tool toggle | memoryOn=false in the call so only read_file is listed |
| agent.SendWhileBusyTest.supplementIsInjectedBeforeTheNextStep | A | 2.2.13 (dba9946) removed the datetime tool | Uses calculator(1+1) instead of datetime; injection assertions unchanged |
| agent.V1100Test.policyScalesWithTheContextWindow | A | 2.2.17 D (c4eeb94): CompactPolicy.trigger is 90% of the planner's hard budget | Expected 2048*9/10 |
| agent.V1100Test.permissionsAndPromptWithTheNewTools | A | 2.2.2 (6e9df34) "9 unified tools": recall folded into search_local, RecallTool only a legacy name (not in AgentTools.all) | Prompt assertion checks search_local( instead of recall( |
| agent.V1100Test.agentLoopUsesRecallThenMemory | A | same (6e9df34): recall no longer offered; search_local covers past chats via RecallTool | Script calls search_local; expected steps [search_local, memory] |
| agent.V1100Test.workspaceResolvesToDownloadsAndFallsBack | A | 2.3.3 (1480470) added WorkspaceLocation.CUSTOM 自定义位置 | Expected labels list includes 自定义位置 |
| agent.V1120Test.groupedPromptFitsBudget | A | 2.2.2: schedules removed (1a213c5); phone moved to legacy, not offered (6e9df34) | Dropped phone( / schedule( presence; asserts schedule( absent |
| agent.V1120Test.promptWithEveryToolStaysSmall | A | 2.2.13 (dba9946) removed move_file | Checks write_file( and plan( instead |
| agent.V1140Test.lazyGroupsAreListedByNameOnly | A | 2.2.2 (1a213c5) removed terminal/run_command; only PHONE is lazy (ActivateTool.LAZY) and phone left AgentTools.all (6e9df34) | Builds the prompt with AgentTools.all + PhoneTool and checks phone is folded under "More" |
| agent.V1140Test.activateReturnsTheGroupsUsage | A | same (terminal, schedule removed in 2.2.2) | Activates group phone and tool name calculator |
| agent.V1140Test.rackRules | A | 2.2.2 (1a213c5) removed SHELL and CRON rack slots → 7 modules | Expected size 7 |
| agent.V190Test.calculatorEvaluatesSafely | A | 2.7.0 Beta2 (02ac10b) new calculator: round() takes 1 argument (old 2-arg Calculator removed in 2.2.13) | round(pi)=3.0 |
| agent.V190Test.loopRunsToolsAndFeedsResultsBack | A | 2.2.13 (dba9946) removed list_dir | First step uses calculator; expected [calculator, read_file] |
| agent.V190Test.malformedCallIsRetriedOnceThenGivesUp | A | 2.2.13 (dba9946) removed datetime (the unknown-name hint path made it look like the malformed step was the only one) | Uses calculator instead of datetime |
| agent.V190Test.stepLimitStopsTheLoopWithASummaryTurn | A | 2.2.13 (dba9946) removed datetime (unknown name → silent retry, not a step) | Uses calculator calls |
| agent.V190Test.malformedCallsAreReportedNotRun | A | 2.2.8 part A (b4f2cb9) tolerant tool-call parse reads `name(…)` after a registered tool name; `{"tool": read_file(a.txt)` is now a read_file call (other 4 malformed cases still Malformed) | That one input now asserts a read_file Call (note: positional unquoted arg a.txt is dropped → args={}, loop then reports missing path) |
| agent.V200BrowserSearchTest.promptStaysSmall | A | 2.7.0 Beta2 (726861b) web_search description gained the web_fetch hint | Length bound ≤ 60 chars |
| core.ThinkParserRegressionTest.answerMentioningThinkTagAfterBareClose | A (flag) | 2.2.8 part A (b4f2cb9) added ThinkParser.stripTags: stray/echoed <think>/</think> are removed from visible text (intentional, own test strayTagsAreStripped). Classification is still right (text stays in answer, thinking closed); only the literal tag text is dropped | Expected answer "答案里提到  标签" |
| engine.V178Test.splitterBareCloseBeforeALaterOpenTagIsReasoning | A (flag) | same (b4f2cb9). Streaming splitter still keeps "y<think>z" (asserts pass) while stored ThinkParser gives "yz" → small streaming-vs-final display mismatch for answers that quote the tag | Only the ThinkParser.parse expectation changed to "yz"; splitter assertions untouched |
| engine.V178Test.noExistingKeyOrDefaultChanged | A | 2.2.16 (c4c5464) 下载换源: downloadSource default HF_MIRROR → AUTO; plus ~37 settings keys added since (no 1.7.7 key removed, no other default changed — verified by dumping AppSettings()) | DEFAULTS_177 downloadSource → AUTO; "keys added after 1.7.7" set refreshed to the current key set |
| data.V1147WelcomeTest.textsAndDisclaimer | A | 2.3.1 (b18f430) 多语言界面: welcome texts moved to string resources; WelcomeScreen.kt references WelcomeText.* (WelcomeText values themselves unchanged and still asserted) | Source check looks for WelcomeText.START / WelcomeText.DISCLAIMER instead of the literal Chinese strings |
| engine.V1102Test.agentPillIsTopLeftAboveTheTextField | A | 3.0.0 Beta6 (30494ba) 自定布局: composer buttons are rendered from HomeLayout rows (renderItem + LayoutRow), not inline in order | Rewritten: HomeLayout.DEFAULT has AGENT first in UPPER; UPPER LayoutRow is below the 编辑消息 row and above BasicTextField; agent pill compact + onToggleAgent |
| engine.V1102Test.thinkingAndSpeedStayInTheBottomRow | A | same (30494ba); thinking is now ThinkPill (not ComposerPill) | Rewritten: DEFAULT LOWER = THINK, SPEED / VOICE; LOWER row after the field; 2 ComposerPill + 1 ThinkPill + 1 SpeedChip |
| engine.V213SimplifyTest.npuOnlyWhenGenieXIsUsable | A | 2.2.16 (c4c5464) 模型与加载合并: the settings page is now 模型与加载 | Expected reason string updated |
| files.FilesLogicTest.systemFolderOrderFollowsReservedList | B | 2.3.2 B (9e52547) added CHARACTERS to StorageLayout.RESERVED (migration keeps it out of the workspace) but did not add it to SystemFolder. Effect: FileProtection.isFixed("characters") is false and FilesNaming does not refuse the name, so the in-app Files page lets the user rename/move/delete IRIDIS/characters (the 角色卡 store) and it shows as an ordinary folder. Fix needs a new enum entry + localized label (strings in 7 locales) + icon mapping in FilesScreen.systemIcon → not tiny | @Ignore("regression: …") |
| imagegen.ImageCatalogTest.idsUniqueAndKnown | A | 2.5.1 (9d6b651): sd15-mnn (MNN CPU) hidden from ImageCatalog.all (still in builtIn/byId) | Expected listed ids without sd15-mnn |
| imagegen.ImageGenDownloadTest.fullDownloadUnpacksAndIsDetected | A | 2.2.16 (c4c5464) 下载换源: DownloadSources.parseHf only mirrors owner/name HF urls; the fake url huggingface.co/r/… was no longer an HF url, so it was fetched as-is | Fake repo → o/r (test data); expectations unchanged otherwise |
| imagegen.ImageGenDownloadTest.fallsBackToOtherHostAndReportsFailure | A | same + fetchAny (c4c5464) gives each source 2 tries without progress then switches; multi-source failure message lists every source's error | o/r repo; expects 2 mirror tries + 1 huggingface.co; failure message contains "offline" |
| imagegen.ImageGenDownloadTest.nothingToDownloadForHexagonModels | A | 2.4.0 (dfef2be): FLUX.2 Klein is a downloadable sd.cpp model (4 files); no built-in model is file-less any more | Uses FLUX2_KLEIN.copy(files = emptyList()) to keep the "nothing to download throws" check |
| imagegen.ImageGenFilesTest.sizes | A | same (dfef2be) | sizeBytes(FLUX2_KLEIN) = 5 364 719 268; null for a file-less copy |
| imagegen.ImageGenUiTest.requestRules | A | 2.4.0 (dfef2be) FLUX.2 Klein runnable; canGenerate = !running && prompt not blank (2.4.1 b58432e) | Expects canGenerate true for FLUX.2 with a prompt |
| imagegen.QnnSdPipelineTest.rejectsNchwVaeOutput | A | 2.2.12 (9dc3c29) Anything V5 (Local Dream) graphs: SdPipeline supports NCHW VAE output (vaeNchw + toNhwc01), covered by curated AnythingV5V2212Test | Renamed acceptsNchwVaeOutputButRejectsNonRgb: NCHW accepted (512×512), non-RGB [1,512,512,4] rejected |
| imagegen.SelfCheckTest.capableDevice | A | 2.5.1 (9d6b651) sd15-mnn not in ImageCatalog.all → verdicts() has no entry (NPE) | Asserts no sd15-mnn entry; checks SelfCheck.verdict(good, SD15_MNN) directly |
| imagegen.SelfCheckTest.mnnRam | A | same | MNN RAM rule checked via SelfCheck.verdict(…, SD15_MNN) |
| imagegen.SelfCheckTest.reportIsChineseAndListsAll | A | same | Report id list without sd15-mnn |
| knowledge.V210KnowledgeTest.formats | A | 3.1.0 (5348cc2) 多格式识别: PDF text layer supported | pdf → supported; .bin used as the unsupported example |
| knowledge.V210KnowledgeTest.safOnlyFilesAreIndexed | A | same (pdf now counts as a file) | Unsupported entry is a.bin |
| knowledge.V210KnowledgeTest.injectionIsCappedAndAttachedToTheQuestion | A | 2.7.2 (edd1406) 出处带书名: lines are "[n] 《title》（file）：text"; the test split on ASCII ": " so headers were counted (cap itself holds) | Split on full-width "：" |
| knowledge.V210KnowledgeTest.kbSearchTool | A | 2.7.2 (edd1406) source label is "[《合同》（合同.txt）]" (curated V241KbTest asserts the same) | Expected label updated |
| knowledge.V210KnowledgeTest.kbSearchIsOnDemandAndPromptStaysSmall | A | 2.2.2 (6e9df34) 9 unified tools: enabled() no longer adds kb_search for knowledgeOn; search_local searches the knowledge folder | Asserts kb_search not listed and search_local(query)…knowledge folder in the prompt |
| ui.V11010Test.markdownBodyMatchesMessage | A | 2.5.0 (08495f9) design tokens: mdH1 = mdH2 = L (20sp), mdH3 = M = body; hierarchy by line height + weight (curated V301Test pins mdH1) | Sizes now non-increasing (>=); strict ordering asserted on lineHeight and fontWeight |
| ui.V1145BrandTest.appNameIsIridis | A | 2.3.1 (b18f430) app_name marked translatable="false" | Expected XML line includes translatable="false" |
| ui.V1145DrawerTest.readoutHasDataForEverySlot | A | 2.2.2 (1a213c5) removed SHELL and CRON rack slots | Expected 7 modules |
| ui.V1147LicenseTest.aboutPrivacyTextIsAccurate | A | 2.6.2 CHANGELOG "隐私说明精简" (about262_privacy, b583948) + 2.3.1 (b18f430) strings moved to resources | Checks resolved ABOUT_PRIVACY (本机完成 / 智能体 / 下载模型), old wording absent, AboutHeroCard kept |
| ui.V1147LicenseTest.npuRuntimeAsksForConsent | A | 2.3.1 (b18f430) strings moved to resources (consent flow unchanged) | Checks NPU_LICENSE_TITLE/BODY values and the R.string wiring of 同意并下载 / 查看条款 / 下载 / 重试; consent + IrisDialog checks kept |
| ui.V180Test.tokensFollowTheReference | A | 2.5.0 (08495f9) design tokens (IrisCorner.M = 20dp, IrisFontSize 28/20/16/14/12) | large 20dp, row 16sp, largeTitle ≥ 28sp |
| agent.V190Test.malformedCallIsRetriedOnceThenGivesUp（二次） | A | 首次格式错误改为保留折叠卡片（AgentLoop “attempt 1 is kept”） | 期望改为 [格式错误, calculator] |
