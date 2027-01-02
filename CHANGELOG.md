# 更新日志

发布版本记录见 [GitHub Releases](https://github.com/WWRJ3321/IRIDIS/releases)。本文件从开源首个版本开始记录。

## 4.0.3 第5包（4000305）
- 去掉应用内灵动岛（下载进度看对话页下载条 / 标题胶囊）
- 半折叠思考：思考进行中只露最后 4 行、顶部渐隐、自动跟到底，点正文看全部

## 4.0.3

- 4000304（4.0.3 第4包，RJ 反馈）：MobiInfer 卡片加五档精度切换（HQ2 / Mix23 / HQ3 / HQ4 / HQ5，官方魔搭各仓库，23.8–38.4 GB）；设置「默认后端」去掉 MobiInfer 行（它自己先用 NPU，原来只显示自动/CPU/GPU 像不能用 NPU）；内存提示按 8 GB 算。
- 4000303（4.0.3 第3包）：接入 MobiInfer（上海交通大学 IPADS-SAI，v0.5.16.1，Apache-2.0 + 商用附加条款）：不进 APK，首次加载时从其官方 GitHub Release 下载安装包（固定 SHA-256），解出 lib/arm64-v8a 的引擎库到 filesDir/mobi，按依赖顺序 System.load；同名 JNI 外壳 com.mobiinfer.demo.LlamaEngine；MobiEngine（历史不变只提交新一句，否则 fullReset + restoreHistory）；HTP 崩溃标记回退。推荐列表 Qwen4-35B-A3B（魔搭 fengerhu1/…-hexagon-iq2-nl-g16，主干 + 专家 + DFlashSpine 草稿约 23.7 GB），仅骁龙 8 Elite / Gen 5 显示。与 GenieX 同名 libllama.so 互斥，需重启切换。移除 Edge0（libiris_edge0.so、cpp/edge0、build-edge0.sh、ModelFormat.EDGE0 → MOBI）。开源许可页、README、THIRD_PARTY_NOTICES 注明商用须另签。r403_n4。V4000303Test。
- 4000302（4.0.3 第2包，群友反馈）：① 知识库注入上限 INJECT_SNIPPETS 2→5、INJECT_CHARS 1200→2400（条数仍按相关度自适应，KbBudget 15% 限制不变）。② 智能体+思考：调用写在未闭合 <think> 末尾（流被截停）时照常执行（OpenThinkCall），不再判空回答后催答导致任务中断。r403_n2/n3。V4000302Test。
- 4000301（4.0.3 第1包）：引擎升级 llama.cpp b13852、MNN 3.6.3。

## 4.0.2

- 4000203（4.0.2 第3包）：RJ 反馈带 3 张文章图片问「给这篇文章写读后感」，知识库插进无关的《疯狂动物城》读后感，Gemma 4 E4B 跟着写偏。KbGate：用户消息带附件时不检索知识库，除非明说「知识库 / 我的资料」等。更新历史 r402_n5。V4000203Test。
- 4000202（4.0.2 第2包）：#43 中间的回复也能重新生成（⋯ 里「从这里重新生成」，MessageVersions.regenerateFrom：前面那条用户消息原样再答，原回复和后面的对话存成该用户消息的上一个版本；最后一条仍走原重新生成）。清理：删剪贴板提示条 ClipSuggest（163 行，3.5.4 起无调用方）、OcrDiff（OCR 已砍）、废弃的 callInOpenThink、无 @Preview 的 ui-tooling 依赖、22 条无人使用的字符串（×6 语言）；对应旧测试删除。更新历史 r402_n4。V4000202Test。
- 4000201（4.0.2 第1包，安全三条最小一刀）：M7 无痕对话不注入、不写长期记忆（memoryInjectFor / saveMemoryItem / 智能体 memory 工具 / 知识库引用计数），角色卡对话不提议、不写记忆（MemoryScope）；PiiGuard 识别身份证（校验位）、银行卡（Luhn）、验证码、密码、密钥令牌，记忆拒收、不提议。A6 工具结果里伪造的对话 / 工具标签去尖括号，外部来源（web / browser / screen / mcp_*）前加「只当资料」说明（UntrustedText）；读过外部内容后 web 下载或打开带大段参数的链接改为先问；MCP「允许一次」不再放行整个服务器；McpClient 不自动跳转、SSE endpoint 须同源。A7 GuiSafety：补银行 / 支付包名与 App 名（按名字启动也拦），微信 / 淘宝等进支付页交给用户，聊天 App 回车和无文字按钮先问，系统权限 / 安装页点击先问，输入高敏信息先问。公共目录记忆镜像未改（RJ 既定设计）。更新历史 4.0.2（r402_n1–n3）。V4000201Test。

## 4.0.1

- 4000104（4.0.1 第4包）：工坊「小游戏」改名「小应用」（b404_mg*、b704_game*，六语言），手柄图标换成四格 IrisIcons.Apps（文件卡、网页全屏顶栏、工坊入口；内置示例游戏仍用手柄）；生成提示词改为工具或小游戏都可；更新历史加 r401_n3。V4000104Test。
- 4000103（4.0.1 第3包）：从内存卸载模型不再弹确认（RJ：不删文件，没必要），去掉 r401_unload_*；更新历史第 2 条改成智能体网页试运行（r401_n2，六语言）。
- 4000102（4.0.1 第2包）：智能体写完网页自动试运行：隐藏 WebView 离线打开入口页（PagePreview / WebPreview），收集控制台报错、缺失文件、外部资源，有报错交回模型修，最多 3 轮，仍有错在回答末尾说明；通过后试运行卡带文件卡可打开；流式时被藏起来的写文件调用显示「正在写 x · 第 N 行…」。V4000102Test。
- 4000101（4.0.1 第1包，issue #45）：MNN 权重 mmap 缓存（cacheDir/mnn/<hash>）加完整性校验 MnnCacheGuard：加载前删自有标记 iris-cache-ok，成功后重写并记下各缓存文件大小；下次加载前目录有文件却无标记（上次加载闪退 / 被杀）或记下的文件缺失、大小不符（系统清缓存 / 截断）→ 整份清掉重建。根因：MNN 见 sync.static 就跳过写权重直接信缓存，缓存不完整时读到空权重，回复一直「HHHH」；旧版 MNN 文件变短时 mmap 返回空指针不检查而闪退（3.7.4 日志 fault 0x0 于 load llm.mnn weights）。聊天顶栏模型菜单与模型页「卸载模型」加确认（r401_unload_*）。更新历史加 4.0.1（r401_n1–n2）。旧测试版本名断言放宽到 4.0.x。V4000101Test。

## 4.0.0

- 4000056（正式版第3包）：设置页去掉「重看 V4 开屏」（v4i_replay，六语言字符串一并删），V4 开屏仍按版本自动弹一次。V4000056Test。
- 4000055（正式版第2包）：「更新历史」把 Beta1–Beta8 合并进 4.0.0 一条，精简为 9 项（r400_n1–n9，删 r400_n10–n12 与各测试版说明字符串）；设置与工坊去掉「预览圣诞雪」（SnowPreview 一并删除）；V4 开屏卡片六行改为全新外观、同声翻译、语音输入自动整理、长任务模式、老芯片 GGUF、工坊，不再写「版本开屏」和小游戏。「重看 V4 开屏」暂留，发布前关。V4000055Test。
- 4000054（正式版）：versionName 改为「4.0.0」；「此次更新」首条为 4.0.0 汇总（r400_n1–n12，六种语言），从 3.x 升级的用户看到 Beta1–Beta8 的主要变化。功能与 Beta8 第3包（4000053）相同。V4000054Test。

## 4.0.0 Beta8

- 4000053（Beta8 第3包）：按外部《Beta7 实用性改进报告·第二版》修 5 处。autoTitle 在无痕对话直接返回；只改字保存（改回复 / 编辑用户消息）不再问通知和后台运行；没正文的回复（只有错误）不显示复制、朗读；工具箱「找文件」空结果改用 b8_fl_noname（v30_fl_nothing 仍给识屏用）；文本附件被截短时卡片上显示 b8_att_partial。V4000053Test。
- 4000052（Beta8 第2包）：按外部《Beta7 实用性改进报告》修 5 个断点。发送：EngineManager.nothingToLoad（扫描过目录、没在加载、无默认 / 上次 / 刚下载的模型）时 ChatViewModel.send 拒收，提示 b8_need_model，字与附件留在输入框；「记住：」「打开某应用」、对话模式手机快捷指令不受影响；通知 / 后台运行授权改为消息真的收下后才问。推荐：内存提示非「够用」时不标「适合你的手机」，首推标题改「推荐模型」。旧模型提示：IrisApp 首次启动记下 下载/IRIDIS/models 是否已存在（LostModelsHint.recordFirstLaunch），本次安装自己建的目录不再误报。工具箱语音转文本：没装识别模型时按钮为「先下载语音识别模型」，点了去下载页，不录音、不要麦克风。下载页：通知权限改为第一次点下载时问。V4000052Test。
- 4000051（Beta8，最后一个测试版）：按问卷反馈修。悬浮菜单与悬浮面板改用 BackLayout，拿到焦点时返回键先关自己，不穿透到下层应用（菜单改为 FLAG_NOT_TOUCH_MODAL 可取焦点，点外面照旧收起）。悬浮球新增「闲置时不透明度」（floatAlpha，20–100%，默认 60% 同原来贴边时），不贴边时闲置也按它变淡。更新说明加 4.0.0 Beta8。V4000051Test；旧版本测试的版本名断言放宽到 Beta7/Beta8。

## 4.0.0 Beta7

- 4000050（Beta7 第11包）：并入外部 Beta7 复核修复（fix/beta7-review，基线 4000049）。备份：恢复改事务式（RestoreTransaction），替换前保留旧数据并记录进度，任一步失败或中途退出都回滚，恢复后自动重启；按备份里的偏好选工作区目标，私有与下载目录互相恢复都对；旧备份缺技能或记忆时按实际内容提示。撤销按操作分组，空目录、500 个文件、进程重建后都能撤销。知识库：授权目录导入重名分配并核对文档身份，索引暂时读取失败可重试，分块不切断 emoji 等 Unicode。会话：删末条消息同步历史检索，来源、引用数、记忆建议随回复版本保存。下载：刷新保留已下部分，续传校验偏移，错位响应不覆盖。引擎与 API：切换引擎按请求取消，Edge0 慢消费不丢字，API 优先完整模型 ID、统一异常终止与错误结构，LiteRT 上下文检查抽成 LiteRtCtxGuard（Lite 可编译）。生图按任务区分回调；合并字幕、英文听写词间空格、流式翻译重复前缀修复；生图模型说明与内存提示进多语言资源。构建：Lite 不打包 MNN 桥、lint 用 ASM 9.8、MNN 固定版本，CI 改 Full/Lite 双变体。Beta7ReviewRegressionTest。
- 4000049（Beta7 第10包）：按 12-28 全面审查修 P0 与小改动 P1。智能体：web / web_search 带 url / link / href / save 时不再用用户整句补 query；generate_image(list_tags=true) 不补 prompt；send_file 位置参数读成 path；GuiIntent 收紧（「能 / 会 / 可 / 要」后的动词、问句结尾、超长句不算操控手机）。备份：恢复逐文件兜底（Backup.restoreChecked / After），部分失败提示后重启，全部失败不重启；旧备份 files/memory 写回当前记忆目录，两份以 config/memory 为准。LiteRT：复用会话按 max(估算, getTokenCount + 末条) 计预算，图片每张按 300 token，快满时按历史重建；主动停返回 CONTEXT_FULL 保留已写内容。小游戏：没写到 </html> 不保存并说明原因；沙箱注入内存版 localStorage / sessionStorage。生图撤销换模型只退模型、步数、CFG、尺寸，开始生成清快照。2027 彩蛋等开屏、更新说明、导览结束且首次安装早于 2027-01-01 才弹。切换对话退出编辑并放回草稿；存进小游戏改 IO 线程、5 MB 上限。知识库满后先提示「只收录了前一部分」；语音也拍记忆快照。排队提示、后台忙提示、缺组件提示、加载保活通知、思考提示、温度提示、语音固定句改资源字符串（API 返回统一英文）。平台无关：脚本与测试去掉写死的本机路径，.gitignore 补构建目录与杂项。V4000049AgentTest / DataTest / UiTest / EngineTest。
- 4000048（Beta7 第9包）：记忆与知识库修复（只修 bug，不改界面、开关与存储格式）。A1 槽位规则收紧：住址只认「住在 / 住 / 搬到 / 搬去 / 定居 / 老家是」（去掉单独的「在」，「我在减肥」不再顶掉「我住在香港」）；「以后…」规则整句相同才算同一条（原来只比前 4 字）。A2「记住：…」与 memory 工具不写 target 时按内容判类型（MemorySuggest.classify：身份 / 过敏忌口 → 关于你，喜好与「以后…」→ 偏好，其余 → 事实），确认文案分「之后每次对话都会参考 / 聊到相关话题时会参考」。A3 新说法是旧说法的更详细版本（包含且更长、无否定）→ 更新而非「已记过」（MemoryMerge.moreDetailed）。A4「相关记忆」块只留最近 2 条用户消息、跨轮去重、每轮最多 3 条（MemoryTurns）。A5 事实召回加覆盖度门槛（≥2 个词，或问题里的整词原样出现；MemoryRecall.covers）。A6 删 / 改「关于你 / 偏好」后记忆 epoch+1，冻结快照下一条消息重取；清空记忆一并删 USER.md.bak / MEMORY.md.bak / memory.json.bad-* / .tmp。A7 补向量改每 1000 段或 30 秒整文件存一次（KbVecSave），在锁里拷贝、出锁写盘；补向量协程兜底异常（含内存不够）只标失败；知识库总段数上限 2 万段（KbCap，超出的新文件只收录前一部分）。A8 删知识库文件 / 文件夹后立即清理不再用的向量（KbSemantic.prune，知识库空了删向量文件）。A9 混合检索：余弦前 2 名且 ≥ 门槛 + 0.2 的段关键词没命中也放行。A10 出处「第 N 段」、「引用 N 段知识库」、智能体记忆确认框改资源字符串（不再露出 USER.md）。A11 记忆放在公共下载目录时设置页横幅改说「其他应用可能读到」。A12 PDF / EPUB / Office 超页数或字数时也标「只收录了前一部分」（KbFormats.extract）。V4000048Test。
- 4000047（Beta7 第8包）：工坊点子（如「解释代码」，提示词结尾带换行）放进输入框后，删光看得见的字常留下一个换行：字不算空 → 不显示占位、工具排不收、框按两行算高，发送键却按「没字」显示语音，看着就是空框撑高回不来（RJ 12-27 截图）。输入框只剩换行 / 零宽等看不见的字符时清空（ComposerInput.settle，打字、外部放字、旧版存下的都管；只剩普通空格不动）。外部放字的光标改由 ComposerCursor.place(text, at) 绑定那段字，只有输入框换成那段字才用，其余一律末尾——原来听写定稿时字没变就不清 caret，下次预填会把光标放进提示词中间（如结尾换行前）。预填走 ComposerDraft.fill。V4000047Test。
- 4000046（Beta7 第7包）：改自己的消息时，输入框顶栏「编辑消息」右边加两段小切换「编辑｜重发」（每次进编辑默认重发，不记上次）。重发 = 原来的编辑后重新发送；编辑 = 只把这条用户消息的文字改掉并存盘（MessageVersions.editTextOnly / ChatViewModel.editTextOnly：附件、引用、版本和后面的回复都不动，不生成，空文字不收），发送键换成对勾（无障碍「保存修改」，重发时「重新发送」），完成后退出编辑并按第6包放回原草稿。改 AI 回复时不显示切换。用户消息长按菜单「编辑后重新发送」改叫「编辑/重发」（RJ 12-27）。V4000046Test。
- 4000045（Beta7 第6包）：仿 DeepSeek（#43）：单击自己发的消息气泡直接进「编辑后重新发送」（同长按菜单那项，输入框变「编辑消息」带 ✕）；生成中、已在改这条时单击不做事；长按菜单照旧。进编辑前输入框里没发的草稿先收起（EditDraft），点 ✕ 退出或改完发出后放回（原来会清空）。用户消息长按菜单去掉「记住这条」（RJ：太小众），回复 ⋯ 菜单与长期记忆其它功能、已存数据不动。V4000045Test。
- 4000044（Beta7 第5包）：聊天里 send_file 发来的 html / htm 文件卡，点卡片改为 App 内全屏运行（HtmlFileRunner，复用工坊小游戏的 SandboxGameView：CSP 禁网络、base https://iridis.local/、0.4 秒兜底加载、2.5 秒未完成重载一次；对话框关闭 / 返回键收起，AndroidView onRelease 销毁 WebView），顶栏可「存进小游戏」；文件超过 5 MB、空文件或读取失败给提示，渲染进程中断关闭并提示。卡片手柄仍只存进小游戏，分享与非 html 文件的点击不变。V4000044Test。
- 4000043（Beta7 第4包）：工坊小游戏 WebView 不再只靠一次布局回调加载——加了定时兜底加载与「没等到页面完成就重载一次」，收起预览时不再清空整个窗口共用 handler 的待办（会吞掉另一个 WebView 的加载）；小游戏页每次进入重读列表、离开收起正在玩的；存进小游戏去掉开头 BOM。计划卡：一个对话只画最新一张（旧计划步骤卡隐藏，前面的说明照常）；计划全部完成后底部计划条停 1.6 秒自动收起，打开早已完成的对话不再出现。对话模式「联网」开关改为回复开始时按当前状态算（和智能体开关一样），重新生成 / 改了再发 / 长任务接着写也带上或去掉联网工具。send_file 文件卡左侧图标按类型（网页地球、图片、音频、视频、代码、压缩包、文本），不再与「存进小游戏」的手柄重复（RJ 12-26）。
- 4000042（Beta7 第3包）：LiteRT 回复按估算 token 在上下文写满前（留 1/16 余量）主动停下并重建会话，修长代码回复两次同处闪退；对话模式「能在手机上运行」不再误判为操控手机（「在/用手机上」后须跟动作词）；新工具 send_file：智能体把工作区文件发到聊天里成文件卡（预览、分享、html 存进小游戏），本对话的文件也列出；按住说话的字插在光标处、替换选中（RJ 12-26）。
- 4000041（Beta7 第2包）：生图模型（SD1.5 GGUF、FLUX.2 Klein 4B、Z-Image Turbo 及其 VAE）加入魔搭下载源，文件与 Hugging Face 同大小同 SHA-256；NPU 版 SD1.5 仍从高通服务器下载。
- 4000040（Beta7 第1包）：按外部「界面审查报告」只做不大改的细节（RJ 12-25）。生图：主按钮固定底栏，按状态显示下载模型/下载中/重试/填写提示词/生成图片/停止，错误跟着按钮；提示词动作改主色文字按钮、分类改页签、新增/管理词库移到分类行末尾；单一尺寸改说明行；换模型尺寸变化给一句说明；重选当前模型不复位，换模型覆盖手调步数/CFG 可撤销。看图页：四等分主操作（复用参数/保存/发到聊天/更多），分享/高清放大/删除进「更多」，图标按钮补读屏名称、48 dp 可点；复用前比对模型和尺寸，有差异先确认（继续/只用提示词）。外部模型弹窗：必填/选填写进标签，地址格式错误即时提示，保存不可用时写原因，「自定义」空表单即选中，换主机不沿用旧密钥、丢弃迟到的模型列表，手填重复提示，选择列表按钮「应用选择（N）」，预设和已选模型改用共享芯片。知识库：重建后显示文件数/段数或失败重试，存放位置单独一行可复制。工具箱：入口位置固定，悬浮窗运行时另加「已开启」。V4 开屏：工坊与小游戏并成一行，新增「老芯片也能跑 GGUF」，文案去掉冒号逗号。

## 4.0.0 Beta6

- 4000038（Beta6 第7包）：生成中粗体、列表等符号不再先露出「**」再跳成粗体，减少出字时的重排闪动。
- 4000037（Beta6 第6包）：生成中尾字按各自年龄淡入，不再一亮一暗；跟随出字时不再闪「回到底部」按钮；输入框有字时长按发送也能语音输入（接在已有文字后）。
- 4000036（Beta6 第5包）：压缩摘要后不再追加「早期细节用 recall 查」（recall 已退入旧工具表、模型手里没有）。
- 4000035（Beta6 第4包）：智能体与手机操作提示词精简（按外部「提示词优化对照」逐条核对后只改字符串）：规则四行压短，去掉「\"system\" 不是工具」（ToolCallParser.ROLE_NAMES 已拦）；调用格式要点挪到示例前；联网段两行并一行；记忆组去掉「更早的对话用 recall 查」（recall 3.7.1 起只在旧工具表）；文件组说明改成「记忆用 memory 改，知识库等只读」；工具签名行压短，generate_image 签名写出 list_tags?；运行时纠错提示（格式错、伪造日志、未知工具、步数上限、@ 工具、空回复、省略、写入截断）与计划块改中文；GUI：AUTOGLM / MOBILE_USE 规则提到动作表前并编号，AUTOGLM 补「没要求不支付、发送、删除」，Tap / Scroll 两种写法合一行；LoopGuard 去掉英文重复，其余 GUI 提示与用户补充、格式错误提示改短中文。骨架标题顺序、工具顺序、「# 今天」不含钟点不变。V4000032Test.promptsTrimmed。
- 4000034（Beta6 第3包）：模型列表（RJ「加载时长和缓存去掉、变矮、规整」）：去掉「上次加载 N 秒 · 已用缓存」行；模型名一行省略；标签行只在「·」后换行（数字与单位不拆开）。
- 4000033（Beta6 第2包）：输入框工具钮间距（RJ「有点宽了」）：44 dp 可点区不变，排间距与 ＋/语音侧留白扣掉 3 dp 透明外圈，看得见的圆钮之间回到 8 dp。
- 4000032（Beta6 第1包）：按「IRIDIS 改进建议」U1 U2（部分）U3 U4 U8 M4-a M8-a A2-a 逐条核实后做。外观：柔光的 6 套配色不再压成纯中性灰，改 Tinted Neutral（页面混主色 2.5%、卡片 0.8%、气泡 6%），夜间四级灰阶 #0D0E11 / #17191E / #22252C / #2C3039（无 OLED 开关，不用纯黑），Material 容器分层；主按钮、选中胶囊、量化切换白字走 AccentFill（≥4.5:1）。新增 IrisStroke（0.5/1.5/2/2 dp），进度环、单选圈、思考竖线、配色选中圈、语音胶囊外圈不再借用 space2 当描边；新增 ui/components/Tags.kt（IrisBadge 只读、IrisChip 可点 44 dp 热区），迁移下载页 Badge、模型页识图标、生图 Pill/TagChip、关于页版本阶段；空函数 Divider() 改为 0.5 dp、描边色 50%、缩进 16 dp 的发丝线。Markdown：H1/H2/H3 22/19/17 sp，块间 10 dp、标题上方 14/8 dp、代码/表格/引用上下多 4 dp；纯 Kotlin LiteSyntax（关键字/字符串/注释/数字，11 类语言，>2 万字不着色），代码块独立顶栏 + 折叠渐隐；行内代码圆角胶囊（drawBehind）；引用块浅底 + 2.5 dp 主色竖条；表格斑马纹 + 可横滑边缘渐隐。U2：灵动岛、关于页光团与阴影、看图面板、选字浮条改为主题派生色（主页星空灰阶、V4 介绍页品牌色与纯白卡片按 RJ 早先决定不动）；IrisTopBar 柔光加状态栏 + 24 dp 淡羽化；柔光下玻璃面板不再叠第二道 .border（经典保留，玻璃管线未删）。U8：经典输入框死分支删除（唯一调用处恒为 modern = true），工具开着时展开「图标 + 名字」，输入框按钮 44 dp 可点区域。M4-a：search_knowledge 走 KnowledgeBase.searchHybrid（BM25 + 向量 RRF），命中后 KbMerge.expand 拼相邻段（700 字）；对话模式的「引用知识库」保持收紧不合并。M8-a：整包备份带上 config/knowledge、config/characters、v3 的 config/skills 与共享记忆（config/memory，恢复写回当前记忆目录），跳过隐藏项与 .trash。A2-a：对话里手机快捷指令（手电筒/亮度/音量/响铃）直接执行，一次性 phone 回合从旧工具表补工具（AgentTools.forTurn）；McpCap.forContext（≤8K 6 个、≤16K 10 个、更大 16 个）；内置 daily-news / note-taking 改用 web / read / write / edit / list。V4000032Test；旧测试按新令牌与 Beta6 更新。；工具按钮仍不展开文字（RJ 3.6.5）

## 4.0.0 Beta5

- 4000031（Beta5 第6包）：发包必修（外部审查报告逐条核实后修）：检查更新预发布标记参与比较（4.0.0 > 4.0.0 Beta5 > Beta4，-full/-compat 不算）；同声翻译入口等服务进前台再关（最多 2 秒）；朗读采样率加载时缓存，释放先置空；升级迁移记忆时共享目录已有 memory.json 则按条目合并（读不了才退回改名）；聊天文件列表按真实路径去重；加载保活通知 ID 2101→2103、跳转 requestCode 20→22（与生图通知撞号）；高通 NPU 运行库 qnn-runtime-2.50.0.aar 加 SHA-256 校验；崩溃后关 GPU 只看主进程的退出原因。V4000031Test。
- 4000030（Beta5 第5包）：撤下实验性引擎 ARKE Spark（RJ 手机实测：开思考会循环、速度不如 llama.cpp），代码、开关、字符串全部移除；模型设置不再折叠、识图单独一组保留。V4000030Test。
- 4000029（Beta5 第4包）：实验性引擎 ARKE Spark（RJ 自研 CPU 引擎）接入。源码 app/src/main/cpp/arke/（spark.cpp 来自 ARKE v0.4.0-rc1，加 spark_continue 多轮复用；arke_jni.cpp 新写：上下文 512–8192、温度/Top-K/Top-P/Min-P/重复惩罚采样；只导出 JNI）。libiris_arke.so 由 CI native-arke.yml 编（分支 native-arke/b5 → ci/arke-out，sha256 a30431a9…550f）。Kotlin：engine/arke（ArkeTokenizer 按 GGUF 读词表、ArkePrompt 按模型模板、ArkeEngine、ArkeSupport）。设置 › 模型与加载 › 实验性引擎（默认关）；只对 spark2_5 / 28 层 / 2048 宽的 GGUF，CPU 上先试它，失败提示后回到 llama.cpp；首次加载/预填时崩溃会自动停用。模型设置「采样、性能与缓存」不再折叠，识图单独一组。V4000029Test。

- 老芯片（无 i8mm，如天玑 8100、骁龙 855–888）跑 GGUF 不用再找 legacy 安装包，兼容引擎也升到和主引擎同一版，能跑 MiniCPM5：兼容引擎做成「老芯片兼容引擎」组件，第一次加载 GGUF 时弹窗一键下载（GitHub #41）。
- 组件改从 GitHub 发布页（Release 附件）下载，比分支稳；下载总失败时可在浏览器下好 .gz 再「从文件导入」，导入同样校验（#42）。
- 新装默认 44°C 限速、48°C 停止；限速 45°C 以上、停止 50°C 以上标出提醒，拉到「无限制」要确认；老用户已有设置不变（#42）。
- 设置页右上角语言小地球删掉，语言只在「界面 › 语言」（#42）。
- 图标再打磨：技能改标准拼图块（上凸头 + 左凹口）；新增齿轮 Gear（App 设置入口）、手柄 Game（小游戏）；屏幕常亮、灵动岛、处理器、重命名、归档、向左旋转、下载模型重画；知识库回收站文件、重命名、工具箱语音转文字、生图「运行」、调参等处的图标改对。

### 4.0.0 Beta5 技术说明（4000026）

- Components：新增 Id.COMPAT（llama-compat，b13171 = 主引擎同一份 llama.cpp 88405c1 与补丁，CI native-compat.yml 重编，libiris_llama_compat.so 38,146,809 B）；Spec.urls() = Release（components-r1）→ GH 镜像 → 原 components-4.0.1 分支（COMPAT 只在 Release）；known()/match()/importFile() 按 SHA-256 + 大小认 .gz 或 .so；needsCompat 按 CpuFeatures 判断，组件页只在需要时列出。
- LlamaNative.unavailableReason 改为成功才缓存（组件下好不重启可用），CPU 不支持 / 主库失败记 permanentFailure；兼容库先 loadLibrary（旧 legacy 包）再 System.load 组件；缺组件弹窗只在 LlamaEngine.ensureHandle 里触发；IrisApp 设 LlamaNative.appContext。
- AppSettings.thermalLimitC 默认 44、thermalCutoffC 默认 48；ThermalSlider.warn / needsConfirm / CUTOFF_WARN_C；CompactTempRow 加 warn。
- IrisIcons 116 → 118（Gear、Game），定义在设计资源 icons-v3/defs.py。
- 测试 v40/V4000026Test；旧测试改为按版本号找 Beta4 条目、温度默认值、小地球已删。

## 3.7.7

- 仓库清理（RJ 12-19 18:38 同意体检结果）：删掉 34 个从没进测试脚本、编不过或断言早已过时的旧测试文件（1.x～2.x 时代；含 V171Test、CoreLogicTest 这类整文件）；其余 80 个能过的旧测试加进 runtests.sh。
- 删掉 55 个代码和测试都不再引用的文案键（6 种语言各一份，共 330 条），包括 3.7.6 删掉的「用 IRIDIS 相机 / 相册」。
- README / README.en：界面语言改为实际的 6 种（去掉印地语，3.5.1 起已移除）。
- Composer.kt 去掉不再使用的 IrisMenu / IrisMenuItem 引用。
- 更新说明 b377_n1 / b377_n2；测试 v37/V3070701Test（更新说明、README 语言数、死文案已删、各语言键与简中一致）。

## 3.7.6

- 系统提示词统一成一套中文骨架（身份、规则、工具、今天、用户设定、记忆），对话、智能体、角色卡都一样。
- 对话模式只开「联网」时，提示词只多几行联网说明，不再带整套智能体规则，回得更快。
- 收键盘时输入框和工具排一起收，不再跳两下；＋ 菜单再点一下能关，加了描边。

### 3.7.6 技术说明（3070601）

- PromptSkeleton（agent/core/AgentLoop.kt）：系统提示统一标题 `# 规则` `# 调用工具` `# 工具` `# 联网` `# 技能` `# 今天` `# 计划模式` `# 用户设定` `# 记忆（冲突时以用户当前说法为准）`；附在用户消息上的块（相关记忆、知识库、世界设定、指令、压缩摘要）继续用【】。
- AgentPrompt.build 全中文（身份一句、调用说明、工具组用中文组名 ToolGroup.label、组提示改中文、todayLine 改「2026-12-17 星期四，Asia/Hong_Kong（UTC+08:00）」）；AGENT_RULES / AGENT_ASK_FIRST 默认改中文（用户改过的照旧）。
- AgentPrompt.buildWebOnly + TurnAgent.webOnly：对话模式这一轮只有 web 工具时，系统提示＝用户系统提示 +「# 联网」3 行 +「# 今天」+ 记忆。
- 记忆：存着的快照标签不变（【关于用户】…），进系统提示时 MemoryPrompt.headings 换成 `## 关于用户`，整块以 `# 记忆…` 开头（原来是末尾一行括号说明）。
- 角色卡：`[char]` `[char's personality]` `[Scenario]` `[Example dialogue…]` → `# char` `# char 的性格` `# 场景` `# 对话示例（只参考风格）`；接在用户消息上的 `[World info]` `[Instruction]` → `【世界设定】` `【指令】`。
- 输入框：键盘开合改看 WindowInsets.imeAnimationTarget（键盘一开始收，工具排就跟着收）；＋ 点外面关菜单后 300 ms 内不重开（ComposerFold.mayReopen），＋ 变成开关；IrisMenu 新参数 outlined（附件菜单用，和输入框同样的描边）；删「用 IRIDIS 相机 / 相册」两项（RJ 16:06）。
- 测试 v37/V3070601Test；旧测试里英文标题断言跟着改。
- 第 2 包（3070602）RJ 16:48 闪退「Padding must be non-negative」：输入框左右让位的 animateDpAsState 用 Snappy（欠阻尼）会冲到 0 以下；改 Smooth（不过冲）并 coerceAtLeast(0.dp)。
- 第 3 包（3070603）RJ 17:05 录屏：收起时卡片下面空一截、展开时工具排被裁——外框整块 animateContentSize 在追内容。新输入框外框不再 animateContentSize；工具排用 expandVertically / shrinkVertically（Smooth），文字区那排自己 animateContentSize，改消息横幅也改成展开 / 收起，＋ 和语音贴底边跟着走。
- 第 4 包（3070604）RJ 17:30：① ＋ 菜单改 AttachDropMenu——从 ＋ 那颗圆用 Bouncy 弹簧长成 ＋ 上方的圆角面板（宽、高、圆角一起变，菜单项后半程淡入，收起 Smooth 原路缩回，带描边），几何 DropMenuGeometry.frame 纯函数、过冲不出负尺寸；② 新输入框键盘收起时还聚焦就 clearFocus（ComposerFold.dropFocus），收起状态不再闪光标。
- 第 5 包（3070605）RJ 17:59 录屏：打字时点 ＋ 键盘被弹层抢焦点收掉、工具排冻住、关菜单再塌一下；收起末段留一块白方块。改：弹层 focusable=false + dismissOnClickOutside + BackHandler，键盘和工具排都留着；本体 p≤0.12 全透明（bodyAlpha），菜单项后半程才显（itemsAlpha）。
- 第 6 包（3070606）RJ 18:02「还不如普通的」、18:04「菜单要在输入框上面，别重叠」：去掉变形，改普通淡入 + 0.94→1 轻放大（160 ms 进 / 110 ms 出，左下角为原点，不弹）；菜单底边 = 输入框卡片顶边 − 8dp（DropMenuGeometry.menuTop），左边对齐 ＋。保留不抢焦点、返回键关、描边。

## 3.7.5

- 语音模型可以随时卸载释放内存（文件不删），也可以设置打开 App 时不预先加载（设置 › 语音 › 内存）。
- 「文字对话也自动朗读」改成边生成边读，不用等整条回复写完。
- 输入框新增「联网」开关：不开智能体也能搜网页、读网页，上下文短得多。
- 外观里去掉了「经典输入框」和「视觉效果」：统一用新输入框，视觉效果固定最高（省电模式和发热时仍会自动降低）。
- 新输入框平时收成扁的一条「＋ · 输入 · 语音」，点进去打字时下面才展开工具；＋ 改成弹出小菜单（拍照、相册、文件）。
- 回复生成时最新的几个字由浅到深晕开，不再一个字一个字硬蹦出来。

### 3.7.5 技术说明（3070501–03）

- RJ 12-19 14:18「一、二做」：GitHub #39（hidektkt，ZONOS3 启动即占约 1.2 GB、只能删不能卸载）+ PR #29 思路（边生成边读；不加顶栏按钮，直接改现有开关）。
- #39：AppSettings.voicePreload（默认 true）；ChatViewModel 启动后 1.5 s 的语音预热在关闭时跳过（Dictation / 语音对话 / 朗读用到时照常 prepare）。SpeechRecognizer / SpeechSynthesizer / Translator 新增 isLoaded；设置 › 语音 新「内存」组：预加载开关 + 「卸载语音模型」（释放识别、合成、离线翻译，文件不删；每 1.5 s 刷新是否已加载）。
- #29：新 ui/chat/LiveSpeak（分句 + 排队）；ChatViewModel.startLiveSpeak 起朗读协程；runReply 在 CHAT 且 autoSpeak 时把回答增量（onAnswerDelta，不含思考）喂进去，正常结束 finish() 读完尾句，停止 / 无输出则 stopSpeaking()，出错读到哪停到哪。原来生成完再 speak(reply.id) 的调用去掉。智能体回复不变。
- 第 2 包（3070502）RJ 15:21「分」：预加载拆 asrPreload / ttsPreload，卸载拆 unloadAsr / unloadTts（离线翻译不再从语音页卸载）。
- RJ 15:21 待办截图：① 对话模式「联网」开关 AppSettings.chatWebSearch，新输入框工具行末尾 Globe 小圆钮（智能体模式不显示）；开着时 TurnAgent.withWeb 把 "web" 加进这一轮临时工具（与手机指令同一条 oneShot 路），只带联网工具走 runAgentReply；联网工具被关 / 拒绝时提示去 设置 › 智能体；NetworkHint 视为能联网。② 外观「经典输入框」去掉，Composer modern 恒 true（classicComposer 字段保留不读）。③ 外观「视觉效果」去掉，GlassPolicy level 恒 2，decorativeMotion 不再看 visualEffects（省电 / 发热照旧降级）。
- 第 3 包（3070503）RJ 15:29 Claude 录屏「平时扁的，一点进去蹦出工具；附件弹出来」：新输入框 ＋（左）和语音（右）固定在文字区同一排，工具排（智能体 / 思考 / 技能 / 联网）用 ComposerFold.showTools（聚焦且键盘开、有字、有附件或引用、改消息、新手引导中）决定显示；录音中、＋ 菜单开着时不切换（ComposerFold.mayChange），避免按钮在手指下挪位。工具排只淡入淡出，高度只由外层 animateContentSize 动一处。＋ 改为 IrisMenu 弹出：拍照 / 相册 / 文件 + 用 IRIDIS 相机 / 相册（原长按功能）；附件抽屉在新输入框里不再打开（耳朵本来就不显示）。新手引导 ATTACH 目标挪到 ＋。
- 第 3 包 RJ 15:33 Claude 录屏「字显现动画」：StreamFade——生成中最后一个 Markdown 块的最新 10 个非空白字按 0.12→1 透明度渐变，每批新字重置、320 ms 内变实；下一块开始时上一块不重置只走完；系统「减少动画」时关闭。
- 新文案 b375_*（6 语言）。测试新增 v37/V3070501Test；V3060501Test、V3070401Test 跟着改。

## 3.7.4

- 设置首页按 模型 / 使用 / 扩展 / 界面 / 系统 重新分组，每项设置的值不变。
- 翻译从语音页拆出来单独一项；生图也能从设置进入；下载源放到模型页底部。
- 性能页不再折叠；外观页的灵动岛、闲言碎语、经典输入框、太阳系收进底部「更多」。
- 新装后先问一句要不要看新手引导，不再自动开始。
- 进入任何设置页都从最上面开始，不再停在上次滑到的位置。

### 3.7.4 技术说明（3070401）

- RJ 12-19 10:46 设置结构草稿（模型 / 下载源 / 性能 / 生成 / 记忆 / 任务 / 提示 / 扩展 / 外观 / 主页 / 语言 / 工坊 / 关于），10:50「以我的为标准再优化」，10:52「先弄出来看看，边做边想」，10:53「地球最多显示两次」。GitHub #36 改编。
- 设置首页：模型（模型与加载、外部模型）→ 使用（性能、生成、记忆、智能体、提示词）→ 扩展（语音、翻译、生图、API）→ 界面（语言、外观、主页布局）→ 系统（存储空间、诊断、新手引导、关于 IRIDIS）。SettingsText.HOME_GROUPS 同步。工坊 V4 前不显示。
- 右上角小地球直达语言页：AppSettings.settingsOpens（每次进设置首页 +1），< 2 才显示。
- 新页 TranslatePage（Route.TRANSLATE / SettingsPage.TRANSLATE），内容即原 VoicePage 底部 TranslateSection；语音页标题改「语音」。SettingsPage.IMAGEGEN → Route.IMAGEGEN。
- 下载源入口从设置首页挪到 ModelsScreen 最底部（onOpenSource）。
- 性能页「高级」折叠去掉（线程数、跑分直接显示）。
- 外观页底部新「更多」组：灵动岛、闲言碎语、太阳系（含回到对准 LOGO）、经典输入框。
- 新手引导：TourLogic.shouldAsk(mode, tourOffered)——完整导览且没问过时先弹「要看看新手引导吗？」看看 / 跳过；设置里点「新手引导」把 tourOffered 一起设 true，直接放。老用户（tour253Done = true）不受影响。
- 新文案 b374_*（6 语言）。测试新增 v37/V3070401Test。
- 第 2 包（3070402，RJ 12-19 11:21）：页面离开导航栈时 SaveableStateHolder.removeState，下次进来滚动从顶部开始（NavState.dropped）；还在栈里的页（如从子页返回的设置首页）保留位置。

## 3.7.3

- 生成设置精简：去掉了 Min-P、惩罚窗口、Presence / Frequency 惩罚、固定随机种子和思考预算，这些都按默认值运行（以前改过的也会回到默认）。
- 去掉了「聊天默认模型」「智能体默认模型」和「识图清晰度」：聊天和智能体都用「默认模型」，识图固定为标准清晰度。
- 智能体设置更清爽：工具权限一键切换「单条询问 / 全部允许」，单个工具点进「单独开关」里开关；计划模式和按需载入工具不再折叠。
- 「自定义指令」搬到 设置 › 提示词 最上面，「更新历史」搬进 关于 IRIDIS；去掉了重复的「性能浮窗」开关和一些多余的小字说明。

### 3.7.3 技术说明（3070301）

- RJ 12-18 19:18 红圈 + 微信 4 条、19:43「先砍功能，暂时不动重排；你说的也做」。设置页分组顺序不动（GitHub #36 重排另议）。
- 生成页：去掉 Min-P、惩罚窗口、Presence / Frequency、固定随机种子、思考预算、自定义指令（搬到提示词页）。单模型 ⚙ 同步去掉 Min-P / 窗口 / Presence / Frequency / 种子；对话页即时参数不再列 Min-P（LiveParams.shown 恒排除 MIN_P）。
- 语义控制板：SemanticPad.GLOBAL_MASK（minP / repeatLastN / presence = false），全局 apply 只写温度 / Top-P / Top-K / 重复惩罚；单模型板同样不联动这三项。
- 旧值作废：AppSettings.retired373() 在读设置时把 minP、repeatLastN、presence、frequency、seed、thinkingBudget、chat/agentDefaultModelFile、visionSide 放回默认；不放进 sanitized()，本地 API 每次请求带的 min_p / seed 等照样生效。ModelOverrides.sanitized() 把这五项单模型覆盖置 null。
- 模型与加载页：去掉聊天默认模型、智能体默认模型（DefaultModels 拿到 "" 即不切换）、识图清晰度（固定 512）。
- 性能页去掉重复的「性能浮窗」（留在开发者选项）。
- 智能体页：「模式」里计划模式、按需载入工具不再折叠；工具区改成「工具权限」单条询问 / 全部允许（AgentText.withAllAllowed：全部允许 = 文件五件套 + 单列工具都设 ALLOW；单条询问 = 去掉这些工具的逐个权限、回到 PermissionPolicy 默认）+「单独开关」行（已开 x / y），点开底部弹层逐个开关、不带说明。拒绝选项不再单独提供（关掉即不执行）。
- 「更新历史」从设置首页搬进 关于 IRIDIS 页。
- 去掉 13 处重复标题意思的小字（预加载上次模型、立即重新加载、自动调线程、深度思考、滑动窗口轮数、每对话策略、许可证全文、开屏动画、触感反馈、提示音、运行状态机架、先问清楚、以文本分享）。
- 新文案 b373_tool_* / b373_n1–n4（6 语言）。测试新增 v37/V3070301Test。

## 3.7.2

- 主页背景的方块太阳系改成默认关闭，想要可以在 设置 › 外观 里打开。
- 主页的问候语每 10 秒换一句，连点 5 下 LOGO 也能马上换一句。
- 桌面图标背景的混色淡了一些、过渡更柔和。
- 侧栏聊天记录滑动更有弹性：每一行会稍微慢半拍再跟上，离手指越远慢得越多，停下时顺着曲线归位。

### 3.7.2 技术说明（3070201）

- 太阳系背景默认关：AppSettings.homeSolar → 新键 homeSolarOn（默认 false）。设置存档 encodeDefaults = true，老键人人存着 true，只改默认值关不掉，所以换键；老键被 ignoreUnknownKeys 忽略，所有人升级后先关着。新手引导 SOLAR 一步说明换成 tour372_solar_b（外观里可以打开），目标仍是 LOGO。
- 主页问候：取消 3.2.0「连点 7 下」彩蛋（不再记 eggsFound「home-spin」）；HomeMotion.ROTATE_MS = 10 s 轮换一句，连点 ROTATE_TAPS = 5 下（两下间隔 < 600 ms）立刻换一句并转一圈，tick 变化后计时重来（LaunchedEffect(tick)）。第 0 句是问候（节日当天节日问候），之后按 IdleQuips.at 轮换碎碎念（随机种子、不连续重复）。HomeMotion.line 纯函数。
- 桌面图标背景混色（RJ 12-18 13:30 更正：说的是图标背景，不是标志本身）：ic_launcher_background 三团径向混色（青 #BDEBF5、粉 #F4CDEF、淡紫 #D9CEFF）各档透明度 ×0.75、半径 ×1.2（78/74/70 → 94/89/84），更淡、混得更开；标志渐变 #5B6FF5→#1FA8E8（App 内、开屏、字标、桌面图标前景）保持原样。
- 聊天记录滑动延迟：HistoryLag（纯函数）+ HistoryDrawer 接线。列表视口加一层 NestedScrollConnection，onPostScroll 拿列表实际滚动量累计落后量（GAIN 0.15，上限 10 dp，方向与滚动相反），只在落后量不为 0 时逐帧指数衰减（TAU 120 ms，< 0.3 px 归零停帧）；每行 / 分组标题 / 搜索结果 translationY 加 落后量 × weight（手指下那行 0，6 行外 1；手指行号取 fingerHolder 在 visibleItemsInfo 里的位置，惯性滑动沿用最后一次）。系统关动画、生成中（LocalDecorativeMotion）、回收站、拖动排序中不做。只改 graphicsLayer，不触发重组。
- 3070202（RJ 12-18 13:28 截图：没点 LOGO 却自己冒出「别戳啦，我在呢」）：主页的话分两类——IdleQuips.homeIdle（日常几句 + 清晨 / 深夜问候按钟点 +「鸢尾花」）每 10 秒轮换；IdleQuips.pokes（别戳啦 / 转晕了 / 再点要收费 / 痒）只在连点 5 下时说，计时重来，10 秒后回到轮换（LaunchedEffect(tick, pokeN)）。「你发现了一个彩蛋」不再用。murmurs() 保留未用。
- 测试：新增 v37/V3070201Test；旧测试按新行为改（V3060101Test、V3060301Test、V3060702Test、V3060703Test、V3070001Test、V3050002Test、V3050101Test、V3050102Test）。

## 3.7.1

- 智能体的文件工具重新整理成好记的几个：列出、读取、写入、修改、整理（移动或删除，每次都先问你，删了也能撤销），联网也合成一个，能搜、能读网页，还能把文件下载到工作区。老对话里的旧工具名照样能用。
- 问到文件时智能体会先看再答：每次任务开头它就知道工作区里有哪些文件，不会再说「文件夹是空的」或者编造文件内容；能看图的模型还能直接读工作区里的图片。记忆和知识库它也能查看（只读），改记忆仍然只通过记忆功能。
- 「下载/IRIDIS」文件夹更整齐了：角色、记忆、知识库、技能都放进 config，原来的备份和日志放进 backup。打开了「全部文件访问」时第一次启动会自动整理一次，重名的文件不会被覆盖（会加「（迁移）」）；没打开时一切照旧放在原处。计算器工具默认关了，需要可以在 设置 › 智能体 打开。
- 智能体不会再乱读文件了：打招呼、闲聊、一般问题它直接回答，只有你提到文件、工作区、记忆或知识库时才去看；读很长的文件时会告诉你只读了一部分，不会一直往下翻到步数用完。
- 问「今天的新闻」这类问题时，联网搜索只找最近的结果并标出日期，不会再把几个月前的旧闻当成今天的；回答里的长网址改成显示简短的网站名，点一下就能打开。

### 3.7.1 技术说明（3070101）

- 工具拆开版 11 个（RJ 12-17 21:28 定稿，实测 Qwen3.5-4B 拆开 67% vs 合并 57%）：list（path?/name? 通配/contains? 内容，递归扫描上限 5000、结果 40 条；工作区 + 只读 config/，PDF/Office 取文字层；config/knowledge 逐字没结果时回退知识库检索）、read（offset/limit；图片在能看图的模型上随工具结果进多模态，只留最新一张并缩到识图尺寸）、write（含 append）、edit（old/new，保留 EditPatch 与 line 插入）、tidy（move|delete，只限工作区，permissionFor 恒为询问（拒绝除外），删除整份备份进 agent-undo，文件夹删除按批次一次撤销，移动记录 movedTo 撤销时移回；上限 500 个文件 / 100 MB）、web（query 搜 / url 读 / url+save 下载：SafeHttpClient.download 流式写盘、只连公网、超限报错不截断、200 MB、步骤卡片显示进度、可停止、不覆盖重名加 (1)、可撤销）、plan、skill、screen、generate_image、mcp_*；memory 保留（记忆写入只经它），calculator 保留默认关；删 activate。旧名 list_dir/read_file/write_file/edit_file/search_local/search_files/kb_search/web_search/web_fetch/delete_file/move_file 由 LegacyCalls 换成新工具和参数，ToolCallParser 别名表同步；设置里旧工具名的开关 / 权限搬到新名字（AgentSettings.renamed371，旧键保留）。
- 路径可见性 AgentPaths：config/（memory 虚拟 USER.md/MEMORY.md、knowledge、characters、skills）只读，write/edit/tidy 拒绝；models/、chats/、backup/ 不对智能体开放（绝对路径、../、IRIDIS/ 前缀都识别）。
- 提示词：调用示例用真实工具名和参数（list {"path": "."} 等，按开着的工具挑），去掉「工具名 / 参数」占位与「不要照抄示例」；规则改为问到文件 / 工作区 / 记忆 / 知识库先 list/read 再答、不编文件内容（去掉 Use tools only if needed）；新增 # Workspace 段说明 config/memory 是记忆、config/knowledge 是知识库。任务开头在最新用户消息上挂工作区文件名清单（WorkspaceNotes：最多 40 行，超出「还有 N 个」；接着上一轮时只报新增 / 删除，没变化不报），系统提示保持不变。
- 数据结构（IridisLayout，标记 .iridis-layout-v3）：有全部文件访问（或私有目录模式）时迁移一次：skills/ knowledge/ characters/ → config/，旧 config/ 的备份与日志 → backup/，重名加「（迁移）」不覆盖；下载/IRIDIS 且有全部文件访问时记忆（memory.json）搬到 config/memory，并写 USER.md / MEMORY.md 镜像。标记写上前一切按旧路径读。SkillCatalog / KnowledgeBase（含 SAF 基准）/ CharacterStore / 备份默认位置 / 文件页（新增 backup 系统文件夹）/ 存储空间跟随。StorageLayout.RESERVED 加 backup、chats。
- 未做：models/ 分 text/voice/embed、聊天记录（conversations + attachments）移到 chats/（见 work/dev-3.7.1.md）。
- 测试：新增 v37/V3070101Test。
- 3070102（RJ 12-17 22:24 录屏：只说「你好」，模型连读工作区 ATRI.txt 到 8 步上限）：工作区文件名清单不再挂在最新用户消息上，改放系统提示末尾单独一段「〔工作区现有文件（仅供参考，用户没提到就不要读）〕」，接着上一轮只把变化作为单独标注的一段放在新用户消息前面；判断能否接着上一轮时去掉系统提示里的清单段（WorkspaceNotes.baseSystem）。默认规则改为打招呼 / 闲聊 / 一般问题直接回答不调工具，只有明确提到文件 / 工作区 / 记忆 / 知识库或需要查资料时才用，清单仅供参考；调用示例旁加反例（你好 → 直接回复）；提示词去重精简：# Workspace 段并进 Files 组说明，规则与六个文件 / 联网工具说明缩短，清单上限 40 → 20 行、标题行去掉「要内容先 read」。read 没读完时提示「文件共 N 行，已读到第 X 行」，同一次回复第二次读同一文件起提醒停下作答并告诉用户只读了一部分（progressNote）。步数上限 8 是 AgentSettings.DEFAULT_MAX_STEPS（2.1.0 起未变，3.6.3 只加了「无限」档）。另（同包，RJ 12-17 真机：「今日新闻」搜出几个月前的旧闻、回答里贴整串长网址）：系统提示加一行当前日期（AgentPrompt.todayLine：日期 + 星期 + 时区，不含钟点）；搜索时效词（今天 / 今日 / 现在 → 一天，最新 / 最近 / 新闻 / news → 一周，Fresh）按后端加时间过滤（谷歌 tbs=qdr:d|w、必应网页 filters=ex1:"ez1|ez2"、必应新闻 qft=interval="7|8"、DuckDuckGo df=d|w、SearXNG time_range），过滤后没结果再不过滤搜（「今天」类把日期拼进搜索词）；每条结果尽量带 yyyy-MM-dd 日期（RSS / 页面日期、「3 小时前」、网址里的日期，SearchText.isoDate），时效查询按新到旧排；工具结果最后一行「今天是 …，早于近几天的结果不要当成今日新闻……引用写 [1]、[2]，不要贴整串网址」。渲染兜底：Markdown 里的裸网址显示成主域名短链接（ShortLink.label，沿用原链接样式，点开是完整网址）。测试：v37/V3070102Test。

## 3.7.0

- 可以在 App 里直接更新了：发现新版本时会显示更新内容，点「下载并安装」就在 App 里下载（能看进度、能暂停接着下），下好会检查是不是官方安装包，再交给系统安装，聊天记录和设置都不会丢。GitHub 慢的话，可以在「关于」里填一个下载镜像。
- 新增语义控制板（设置 › 生成，每个模型自己的参数里也有）：在方块上拖一个圆点，往右回答更放得开、往左更稳，往上更不爱说重复的话，一次就调好温度等七项；正中间是默认。原来的逐项滑块还在「高级」里。
- 主页布局：顶栏分成左、中、右三段，按钮可以拖到正中间了，主页顶栏也按同样的三段摆。以前的布局照常保留。
- 新增「本对话的文件」：长按 ☰ 往下拉就能找到，这个对话里发过的图片、音视频、文档和智能体做出来的文件都集中在一起，可以预览、分享、删除（删除前会再问一次）。
- 新手引导补上了新功能：新输入框、会转的背景、语义控制板、本对话的文件和 App 内更新。看过旧引导的人只会补看这几步，一次。
- 「性能与资源」里的发热设置简化成两根滑块：「限速温度」到点放慢生成，「终止温度」到点立刻停止并卸载模型；拉到最右边就是「无限制」，不再有开关。原来的「过热暂停」去掉了；以前关着的设置现在显示为「无限制」，开着的温度不变。
- 语义控制板更简洁，下面直接显示当前数值。

### 3.7.0 技术说明（3070001）

- App 内更新：UpdateCheck 解析 Release 的 assets / body；pickAsset 按本机变体（nativeLibraryDir 里有 libiris_llama_compat.so = 兼容版）挑 apk（名字带 compat / legacy 的给兼容版，去掉 source / debug / lite）；没有匹配的退回打开发布页。AppUpdater 用 HttpDownload.fetchOnce 下到 filesDir/updates/<名>.part（断点续传，取消保留 .part 可继续），进度通知（app_update 频道，带「取消下载」广播 UpdateCancelReceiver）；sha256 先看 SHA256SUMS(.txt)，再看 GitHub asset digest；再用 PackageManager.getPackageArchiveInfo(GET_SIGNING_CERTIFICATES) 核对包名 = 本 App、versionCode 更大、证书全部 = 54219777…3ea4（UpdateCheck.CERT_SHA256），任一不符删文件。安装：FileProvider（files-path updates/）+ REQUEST_INSTALL_PACKAGES；canRequestPackageInstalls() 为假时弹窗引导 ACTION_MANAGE_UNKNOWN_APP_SOURCES，回来自动续装。下载镜像 AppSettings.updateMirror（默认空 = 只用 GitHub，https:// 前缀或含 {url}），镜像优先、失败回 GitHub；App 内不写死任何镜像。弹窗显示 Release 说明（notesText 去 Markdown 记号）。
- 远程内容：RemoteNotice 读 raw.githubusercontent.com/WWRJ3321/IRIDIS/main/docs/remote.json（公告：id / 多语言 title、body / https url / minVersion / maxVersion / until），跟自动检查更新同一开关、24 小时一次；404 / 坏 JSON 静默；只显示文字，不下发代码。仓库加 docs/remote.json（空列表）。不做代码热修复。
- 二维语义控制板：data/SemanticPad.kt（三点分段线性：x 温度 0.2/0.7/1.3、Top-P 0.80/0.95/1.00、Top-K 20/40/100、Min-P 0.10/0.05/0.01；y 重复惩罚 1.00/1.10/1.30、窗口 32/64/256、Presence 0/0/0.6），中心 = 默认；落点吸到温度 / 重复惩罚刻度，invert 精确反算，不在曲线上 = 自定义。界面 SemanticPadCard 放在 设置 › 生成 与单模型参数页（按引擎支持项 Mask 只写支持的覆盖）。频率惩罚不在板上。
- 主页顶栏三区：HomeLayout.Zone（START / CENTER / END，中区只给顶栏）；没用中区时仍编码 v2，用了写 v3「左/中/右」；v2 读回中区为空。主页 TopBarZones 与布局页 TopEditRow / FitRow3 共用 TopZones（中区正中、不压右区，左区拿中区左边剩余）；拖动按最近区落位，中区空时拖动中显示虚线占位格。
- 聊天文件管理：data/ChatFiles.kt 收集消息（含旧版本、版本分支）附件、智能体步骤图片、write_file / edit_file / move_file 目标、回复里 Markdown 本地图片；ChatFilesSheet（☰ 下拉新增 Kind.CHAT_FILES）按图片 / 音视频 / 文档 / 工作区分组，预览（图片、文本在 App 内，其余 ACTION_VIEW）、分享、删除（ConfirmDialog）；shared_paths 加 files-path attachments/ workspace/。只读现有存储，不改聊天记录格式。
- 新手引导：TourId 加 COMPOSER_TOOLS / SOLAR / SEMANTIC_PAD / CHAT_FILES / APP_UPDATE，TourScreen 加 ABOUT；AppSettings.tour370Done（tour370_done）；TourLogic.mode：没看过 → 完整，看过旧的 → 只补 NEW_370 一次；「此次更新」等补看结束后再弹。
- 发热设置（RJ 12-16）：性能与资源只留「限速温度」「终止温度」两根滑块（CompactTempRow，标题 + 值 + 状态一行，滑块紧跟），最右端 = 无限制 = 存 0（ThermalSlider），存储不变所以老设置自动迁移。删除「过热暂停」：CoolDown.kt、AppSettings.coolPauseC / coolStopNow、EngineManager 的 awaitCool / 立即停止 / 接近上限缩短输出与降思考档、ChatViewModelReply 的思考预算收紧、cool267_* 文案（六语）；性能浮窗温度改按限速温度标色（PerfTone 差 2°C 内橙）。
- 测试：新增 v37/V3070001Test；V267Test 去掉 CoolDown 用例；V3050201 / V3050601 / V3050701 胶囊多一行；V3060701/2/3 release 断言改按 find("3.6.7")；v32 / v35 / V320Zonos 的版本正则放宽到 3.7。
- 3070002（RJ 12-17 真机反馈「太乱」）：SemanticPadCard 只留标题 + 板，删参数格子 / 底部说明 / 「拖一下调 N 项」胶囊（b370_pad_values / hint / badge 六语删除）；板高 = 宽 × 0.65（PAD_HEIGHT_RATIO），去掉四分之一虚线网格，十字中线 alpha 0.22，轴标签 11sp textTertiary 70%；自定义 = 空心实线圆点 + 标题右侧小灰字「自定义」。设置 › 生成 去掉卡片上方重复的分组标题「语义控制板」（改 GroupGap），它滚到浮动顶栏下时会从返回键右侧露出「…控制板」。测试 v37/V3070002Test。
- 3070003（RJ 12-17「看不到参数」，取第一包与第二包中间）：板下两行 13sp 次要色小字读数（无格子 / 胶囊底）——横轴「温度 · Top-P · Top-K · Min-P」、竖轴「重复惩罚 · 窗口 · Presence」，行首更淡的小标签（发散度 / 防重复，一行放不下时省掉），窄屏按项换行不截断；拖动时实时变（不等设置写回），与默认（板中心）不同的数字用主题色，拖动中动到的那行稍加深；自定义显示实际生效值；单模型页只列引擎支持的项。纯函数 SemanticPad.readout / movedRows。新文案 b370_pad_k_temp / k_repeat / k_window / row_x / row_y 六语；b370_n7 改为白话。测试 v37/V3070003Test。

## 3.6.7

- 接云端模型（API）时思考按钮能用了：点一下开关思考，长按选深浅。DeepSeek、硅基流动、OpenRouter、智谱等常见服务都按各自的方式打开，思考过程照常折叠显示；服务不支持时会自动按普通方式回答。
- 通知栏里悬浮窗、模型下载的小图标换成了和其他通知一样的新 IRIDIS 标志。
- 长按 ☰ 展开的小胶囊更省电，动起来更顺。
- 主页背景换成了会慢慢转动的黑白方块太阳系（替代原来的游鱼），聊天页也有淡淡的一层，默认打开；不想要可以在 设置 › 外观 里关掉。

### 3.6.7 第 2 包（3060702）

- RJ 12-16：游鱼背景在手机上不动。原因：HomeFish 的帧循环挂在 LocalDecorativeMotion 上（= 页面在前台 && 没在生成 && 系统没开省电 && 视觉效果≠省电 && 系统没「移除动画」），任一不满足时画完首帧就 break，整个静止；RJ 12-16 确认他手机是开了系统省电模式（常顺带把动画缩放设为 0）。
- 新增 ui/components/HomeSolar.kt（SolarSystem 纯几何 + Clock 帧时钟）取代 HomeFish：同样 6dp 方块点阵、只用灰阶（深色 #E6E6E6 / 浅色 #1E1E1E × 低透明度）。太阳半径 3.4 格、4.5 秒脉动、边缘方块闪；5 颗行星（16 / 26 / 40 / 62 / 96 秒一圈），第 3 颗带卫星（5 秒），第 5 颗带环；轨道斜看（纵横比 0.46）淡灰虚点（预计算、贴格）；轨道外 42 颗星闪烁。角度 = 起始角 + 2π × (累计帧时长 mod 周期)，按整数纳秒取模；时间状态只在 Canvas 绘制阶段读。只在 Lifecycle < STARTED 或离开主页时暂停（回来接着转）；LocalDecorativeMotion=false（省电模式 / 动画缩放 0 / 视觉效果=省电 / 生成中）时降到 15 fps，不停；主页 30 fps；聊天页（有消息）同一层留在消息列表下面，透明度 × 0.4、20 fps，独立 graphicsLayer；主页 ↔ 聊天页浓度用 SolarSystem.Fade 按帧时间缓入缓出 700ms 过渡（中途反向从当前值接着走；省电 / 动画缩放 0 下也渐变），帧循环不因进出对话重启，行星位置连续；不用 Compose 无限过渡 / animate（缩放 0 时跳终值），全由 withFrameNanos 帧时间计算。
- 设置：homeFish（默认关）→ homeSolar（默认开，新键，老存档读成开）；文案 b363_fish / b363_fish_sub 删除，新增 b367_solar / b367_solar_sub / b367_n4；b367_n3 去掉游鱼字样。删除 HomeFish.kt。
- 测试：新增 V3060702Test；V3060301Test 游鱼几何改查太阳系接线；V3060701Test 去掉游鱼逐点对比、更新说明条数 3 → 4。

### 3.6.7 第 1 包（3060701）

- GitHub #34（2233zvvf 12-13「在线 api 开不了思考模式」）：RemoteEngine 原来报 supportsThinking = false（按钮置灰），请求体也不带任何思考参数。新增 RemoteThinking（RemoteApi.kt）：按 baseUrl 域名选写法——DeepSeek `thinking{type}` + `reasoning_effort` low/high/max；智谱 / 火山方舟 / Z.ai `thinking{type}`；硅基流动 / 百炼 / 魔搭 `enable_thinking` + `thinking_budget`；OpenRouter `reasoning{enabled,effort}`；OpenAI 开着才带 `reasoning_effort`；Gemini `reasoning_effort`（关 = none）；其他 `enable_thinking` + `chat_template_kwargs.enable_thinking`（选了档位加 `reasoning_effort`）。400 / 422 时去掉思考参数重发一次，并按「供应商 / 模型」记住本次运行内不再带。ModelDetails.thinkEffort = "remote"：档位原样传服务端，本机不按 token 截断思考，手机发热不降云端档位。
- 通知小图标：FloatingService 原用彩色 ic_iris_mark，DownloadNotifier 用系统下载图标，统一改成白色 ic_stat_iris（悬浮球本身仍用 ic_iris_mark）。
- 审查遗留：HomeFish 每走一步预算分段（起点 / 方向 / 长度 / 累计长度）和外框，density 先按外框、再按段外框跳过（结果与逐段全算一致，单测逐点对比），画格只扫外框；MenuCapsule 展开动画不再每帧重组——显示与否用 derivedStateOf，位置 / 尺寸放到 offset / layout 阶段，圆角用随动画取值的 Shape。
- 删除没有引用的代码与文案：ComposerPillStyle.speedBackground / speedContent / SPEED_MID_MIX / MIN_WIDTH_DP / H_PADDING_DP、SettingsScreens.hueMatrix 与 THEME / DELETE_ALL、AgentText.LOCATION_NOTE、AgentPrompt.ASK_FIRST（已由 Prompts 提供）、MenuCapsule.START_SCALE_X / Y、AttachTrayStyle.DRAG_DP 与未用的 dragPx；字符串 b365_n1、b365_n2、chat_92a62b、settings_9efdd4、settings_37200b、settings_4566dc、agent_6b1d8b（六语）。
- 测试：新增 V3060701Test；V3060601Test 收紧 read_file 断言；V3050201Test 去掉 START_SCALE_Y；V320GridTest 速度配色一条改查「已删」；V3060301Test 胶囊源码检查跟变量改名。

## 3.6.6

- 智能体改文件不用整篇重写了：可以只改其中一段，或在某一行前插入几行，大文件也不容易写坏；还能先看工作区文件夹里有哪些文件再动手。
- 云端模型的上下文不再跟本地模型一样小：默认 64K，可以在模型设置里调到最多 512K；智能体读文件、网页时一次能看到的内容也跟着窗口变大。

## 3.6.5

- 输入框换了新样子：打字区在上，＋、智能体、思考、技能做成一排圆按钮放在下面，打开的变蓝。长按思考选深浅，点 ＋ 打开拍照、相册、文件。想用旧的，在「外观」里打开「经典输入框」。
- 思考按钮：长按出来的档位条最前面多了「关」；开着时灯泡的光芒按档位变多，低一道、中三道、高五道。主页布局页的预览也换成新输入框的样子，拖动圆按钮就能换顺序。
- 语音出字效果更柔和：乱码换得慢了，新字由一团小点聚拢成形，再从模糊变清晰。

## 3.6.4

- 可以发视频了：画面按时间先后抽几张给能识图的模型看；声音模型听得见就直接听，听不见就先转成文字。
- 语音出字的效果以 3.6.2 的「解码」为主，再加一点淡淡的细框、坐标和追踪线，不再用色块盖住字。
- 自带相机左下角加了缩略图，显示手机里最新的一张照片，点开就是相册。
- 修复：识别改口时字会空一下、没给相机权限时拍照打不开、关掉自带相机后又弹出系统相机、横屏时快门看不到、拍出来的照片比取景多一圈、预览时按返回直接丢照片、长音视频转文字内存不够、附件太多超出上下文时报错看不懂、换模型后音频内容丢了、无痕模式还会留下记忆建议、智能体原地打转停不下来等。

### 3.6.4 第 1–2 包（3060401、3060402）

- 视频输入 VideoInput（按上下文大小抽帧 framesFor(ctx)，最多 8 帧 + 声轨）；相机缩略图 LatestThumb；语音效果「融合」（解码为底 + traceAlpha 淡追踪）。
- 原生 native/ctx-guard（7f0bd5a）：多模态内容先和上下文比，超出时报「附件约占 N 个位置，超出上下文」，KV 满不再当成附件失败。
- 转写挪到生成前（ensureTranscripts），音频解码直接降到 16 kHz，截断时提示；复读熔断 AgentStop.REPEATED；无痕不落记忆建议；相机取景宽度按屏幕和剩余高度取小、照片按取景居中裁、预览时返回 = 重拍；多选超额提示；帧缓存原子写入；孤立附件排除派生文件；语音出字段结束不留透明字（glitch.revision）。
- 测试：新增 V3060401Test。

## 3.6.3

- 可以发音频了：在附件里选音频文件。模型听得见（比如 Gemma 4、Qwen2.5-Omni、Voxtral）就直接听；听不见就先用本机语音识别转成文字再发。
- 外观里新增「游鱼背景」：空白主页上点阵小鱼在后面慢慢游。智能体的工具调用次数可以拉到「无限」。
- ☰ 长按出来的小胶囊改成从按钮里延展出来，和模型胶囊一样，不再凭空出现；附件栏只留一个收起箭头。

### 3.6.3 第 1 包（3060301）

- 音频附件 AttachmentKind.AUDIO：听得见的模型转 16 kHz WAV 走 mtmd（原生 has_audio / 纯音频 mmproj，native/av-input 5b561a8），听不见用 SenseVoice 转写。
- MenuCapsule 从按钮延展；HomeFish 游鱼背景（默认关）；AgentSettings.UNLIMITED。
- 测试：新增 V3060301Test。

## 3.6.2

- 自带相机换了新样子：3:4 取景加九宫格，下面一排倍数一点就切；按住倍数左右拖会弹出刻度盘，顺滑变焦，双指捏合也行。点画面对焦，左上角能开闪光灯；铺满全屏，加了自带防抖，按快门会等手稳住再拍。
- 语音输入出字改成「解码」效果：新字先是跳动的符号，从左到右一个个变成真字；也修了松手时还在说、最后几个字被吃掉的问题。
- 推理引擎升级：内置 llama.cpp 升到 b13171，高通 NPU 的 GenieX 升到 0.13.0（需要在设置里重新下载一次 NPU 运行库）。
- 「拍照」和「相册」默认打开手机系统的相机和相册；想用自带的，长按按钮就行。
- 设置里「主页布局」的预览和主页长得一样了；不会思考的模型（比如 VisionPsy2）思考按钮会变灰。

### 3.6.2 第 1–5 包（3060201–3060205）

- CameraZoom.kt（档位 0.6/1/2/2.5/5、刻度盘 logLerp、捏合、对焦、闪光）；Camera2Interop 读物理镜头叠化；CameraStab.kt 陀螺仪补偿（OVERSCAN 1.08，稳拍 ≤400 ms，仅后置）；Dialog 白边 FLAG_LAYOUT_NO_LIMITS；变焦限 30 Hz。
- llama.cpp b12939 → b13171（补丁 rebase），GenieX 0.12.0 → 0.13.0（QAIRT 2.51）。
- 听写 Dictation.tailStart / pickFinal；ThinkSupport.nonThinking。

## 3.6.1

- 主页标志会动了：出现时转着长出来，轻轻浮两下就停下；点它会压扁再弹起来。
- 主页问候改成打字机效果：一个字一个字打出来，后面跟着一条闪动的光标；节日问候和彩蛋碎碎念也一样。

### 3.6.1 第 1 包（3060101）

- 动态主页标志（ChatEmptyState，参数在新文件 ui/chat/HomeMotion.kt）：出现时从 0.72 倍、-40° 用 Bouncy 弹簧转着长到原大；开屏交接（SplashHandoff.active）飞过来那次不长，等交接结束。之后上下浮 3 dp、两个来回（各 1.6 s）就停，不常驻跑帧；LocalDecorativeMotion 为假（回复中 / 后台 / 关动画）时不浮。点一下 squish 0.86 → Rebound 弹回（连点 7 下的转圈彩蛋照旧）。系统关动画：全部直接到位。
- 打字机问候 TypewriterGreeting：整句先用透明色排版（居中、换行不跳），已打出的字显色；每字 55 ms，标点后多停 160 ms，开头等 220 ms；光标是主色 2 dp 细竖线，用 TextLayoutResult.getCursorRect 画在下一个字的位置（不占排版宽度），打完闪 3 下消失；读屏读整句。节日问候、碎碎念同样打字。
- 声纹（RJ 计划「视可行」）这版没做：需要另下载约 28 MB 的说话人模型并改动听写流程，没真机验证风险大，留到后面版本单独做。
- 测试：新增 V3060101Test；V300ReleaseTest / V310Test 期望 3.6.1。

## 3.6.0

- 附件里的「拍照」改成 App 自带的相机：取景、拍完先看一眼，再选重拍或用这张；长按「拍照」仍用系统相机。
- 附件里的「相册」改成 App 自带的照片墙：最近的照片一屏看完，点几张就按顺序选上；右上角和长按「相册」仍能用系统相册。
- 语音输入新增热词：在「设置 › 语音」里写下常用的人名、术语，识别出读音一样的字时会自动换成你写的词。

### 3.6.0 第 1 包（3060001）

- 自带相机 ui/chat/InAppCamera.kt：CameraX 1.4.1（core / camera2 / lifecycle / view，Apache-2.0，THIRD_PARTY_NOTICES 已补）全屏 Dialog 取景（PreviewView FILL_CENTER，黑底白字）、快门（白圈白点，按下缩放 + 轻震）、前后摄切换（没有前摄自动回后摄）、拍后预览「重拍 / 用这张」（按 EXIF 摆正）。照片写 cache/camera/（沿用 24 小时清理），确认后走原 addPicked。首次点按申请 CAMERA，拒绝 → 系统相机；CameraProvider 取不到 / 绑定失败 / 拍照出错 → onFallback 系统相机。长按「拍照」= 系统相机（AttachTray onTakePhotoSystem）。
- 自带相册 ui/chat/InAppGallery.kt：MediaStore 最近 600 张，4 列网格（loadThumbnail + LruCache 160），点选按先后编号、上限 = 本条还能加的附件数，底部「添加 N 张」；右上「系统相册」、长按「相册」= 系统选择器。权限 InAppPhotos.permissions：14+ READ_MEDIA_IMAGES + READ_MEDIA_VISUAL_USER_SELECTED（只选部分时只列选中的），13 READ_MEDIA_IMAGES，12 READ_EXTERNAL_STORAGE（maxSdk 32）；全拒 → 系统选择器。
- 语音热词 voice/Hotwords.kt（纯 JVM）+ voice/IcuPinyin.kt：SenseVoice / Paraformer 是离线非流式，sherpa 热词只对 transducer 有效，所以在出字后按拼音纠正（SpeechRecognizer.cleanup，所有识别模型、听写 / 语音对话 / 本地 API 都生效）。读音走系统 ICU Han-Latin（不加包体积）。两字热词只认同音，三字及以上允许近音（zh/z、ch/c、sh/s、n/l、ing/in、eng/en、ang/an）；英文热词不分大小写按词边界换写法；长的先匹配。设置 › 语音 › 识别「热词」（AppSettings.asrHotwords，一行一个，最多 200 个、每个 2–24 字）。
- 测试：新增 V3060001Test；版本正则放宽到 3.6；V300ReleaseTest / V310Test 期望 3.6.0。

## 3.5.8

- 下载模型和生图的进度也改到页面顶上的标题胶囊里显示：标题旁边转圈和百分比，点一下能看详情或停止；设置等页面不再在左下角弹黑色小岛。

### 3.5.8 第 1 包（3050801）

- 灵动岛整理（接 I-058「标题胶囊自己展开」）：TitleLoadPill 不再只盯 LoadIsland 槽，TitleLoad.pick 按「模型加载 > 生图 > 下载」挑在跑的任务，没有在跑的就停在上一个（结束状态照常停留 1.8 s）；展开卡片的说明、停止按钮跟着任务走（requestStop(id)），结束文字非加载任务用 b358_done / b358_fail。新 TitlePillHost：shown = 屏幕上标题胶囊计数（DisposableEffect 加减），hidden = MainActivity 按顶层页面写入「页面自己显示进度的种类」（生图页 = 生图 + 下载，下载页 = 下载），标题胶囊同样不重复显示。有标题胶囊且不在对话页时，左下角 DynamicIsland 额外隐藏 TitleLoad.SHOWN（生图 / 下载）；对话页仍是小圆点。
- 测试：新增 V3050801Test；V300ReleaseTest / V310Test 期望 3.5.8。

## 3.5.7

- 按住左上角菜单按钮往下拉，除了无痕、分享、重命名、删除，上面多了生图、工具箱、文件、设置四个工具；往右拉直接打开聊天记录。
- 修复：语音故障效果的最后几个字不会再一直停在方块上不变成字，坐标标签不再叠成一串，追踪线也不会像删除线一样横穿文字；自己打字或手写时效果马上收掉。

### 3.5.7 第 1 包（3050701）

- 修 RJ 12-13 02:31 录屏（故障输入）：rememberGlitch 的帧循环原来是 LaunchedEffect(g.active())，同一帧里「最后一段刚到期被移除 → 新一段又加进来」时 key 仍是 true、循环却已退出，新段的进度永远停在 0（字一直透明、点阵方块一直在）。改成常驻循环（snapshotFlow 等到有段再跑帧）；另加墙钟兜底 GlitchState.live()：变换（藏字）和叠层都只认没过期的段。几段同时在场时只给最新一段挂坐标标签和追踪线；追踪线锚在字框左下角（贴行底），不再从字中间横穿像删除线。用户自己改字（键盘 / 手写 / 删字）时 glitch.reset()。纯函数 GlitchInput.progress。
- 下拉式侧边栏（RJ 12-13 03:02 计划「下拉式侧边栏，右滑历史，下滑工具」）：☰ 按住下拉的窄条上方加四个工具（生图 / 工具箱 / 文件 / 设置，图标与名称沿用侧栏便当格 IrisIcons + DrawerNavText），细分隔后是原来的无痕 / 分享 / 重命名 / 删除；按住 ☰ 往右拖（横向为主超过 touchSlop，MenuCapsule.opensHistory）= 打开聊天记录侧栏。MenuCapsule.Kind 增 IMAGE_GEN / TOOLBOX / FILES / SETTINGS（isTool），MenuCapsule.all / dividerBefore；原 entries() 不变。
- 测试：新增 V3050701Test；V300ReleaseTest / V310Test 期望 3.5.7；V3050601Test 版本用例改为按版本取条目。

## 3.5.6

- 修复：设置等页面顶上的标题胶囊不再每次进页面都闪一下「已加载」；标题很长时转圈和百分比也不会被挤没，进度未知时只转圈不显示「0%」。
- 修复：收起的附件抽屉不会再被误点到拍照或选文件，读屏也不再读出藏着的按钮；按钮多时输入框的打字区不会再被挤没。
- 修复：语音故障效果里的字会慢慢显现，转写最后一句也有效果，追踪线不再从上一次的位置乱拉；从其它 App 分享过来的文字会接在草稿后面，不会覆盖。

### 3.5.6 第 1 包（3050601）

- 按 12-13 代码审查（3.5.3–3.5.5）修 12 条：TitleLoadPill 只在亲眼看到 RUNNING→结束 才停留「已加载」（TitleLoad.lingerOnFinish 按任务序号判定）、长标题 Text weight(1f, fill=false)、胶囊加 Role.Button + onClickLabel（b356_expand / b356_collapse）、进度未知只转圈（TitleLoad.percentText）；附件抽屉卡片 graphicsLayer clip（挡住范围外点按）、收起 / 已关未拖时 clearAndSetSemantics、按钮 f==0 时不可点，耳朵 stateDescription 按 open 切换、打开或拉过一半移出读屏树；ComposerGlitch 单字重画用去掉透明 span 的纯文字（真字渐显生效）、语音窗口改 GlitchInput.VoiceWindow 记停止时刻、追踪线起点存进 Burst（新听写 / 清空时重置）；下排左组按钮限宽可横滑，文字区保底 120 dp（ComposerInline.startMaxDp）；系统分享用 getCharSequenceExtra 收富文本、有草稿时换行接在后面（ShareDraft.merge）；删死代码 AttachToggle.kt、MenuCapsule 最近对话（recent / MAX_RECENT / Kind.RECENT / RECENT 分隔线 / ChatScreen remember key 里的 summaries）、MenuCapsule 与 ChatTopBar 的 areaW；Composer 离开时 ComposerTray.shownPx 清零；改两处注释（耳朵在右上、胶囊不再有最近对话）。
- 测试：新增 V3050601Test；V300ReleaseTest / V310Test 期望 3.5.6；V3050201Test 去掉最近对话断言；V3030501Test 的 +/− 用例改为确认 AttachToggle.kt 已删除；修 gradle 单测（CI）编译错误与旧失败用例。

## 3.5.5

- 语音输入出字时有新的「故障」动效：新字先以点阵和斜线块闪出来，挂着坐标小标签，然后定形成正常的字（测试版，先只用在语音上）。
- 在设置等页面加载模型时，顶上的标题胶囊会自己展开显示进度，点一下能看详情或停止，不再在左下角弹黑色小岛。
- 长按主页左上角菜单按钮掉出来的快捷操作改成 ☰ 正下方一条窄窄的图标条：无痕、分享、重命名、删除（去掉了最近对话）。

## 3.5.4

- 输入框加高并改成上下两层：上面一排是智能体、技能、思考，下面是打字区和语音按钮。
- 附件改成输入框背后右上的小耳朵：点一下或往上拉，毛玻璃抽屉从输入框背后弹出（拍照、选图、选文件），按住能跟手拖；左侧状态胶囊和上下文胶囊叠放、同高。
- 低速 / 高速 / 极速 移到顶部模型菜单里；侧边栏「监控」卡改成 CPU 和内存两条进度条。
- 修复：抽屉收回时偶发闪退；去掉剪贴板提示条；按住说话时上滑取消的距离加大到 96dp，稍微动一下不再算取消；听写提示缩成一行。
- 合入社区 PR #27 #30 #33（hidektkt）。

## 3.5.3

- 回答下面的引用来源收成一个「来源 · 几条」的小按钮，点开才竖着列出来。
- 「设置 › 语音」里的音色编号和语音打断不再藏在「高级」里。
- 下载 › 推荐 新增南北阁官方 Nanbeige 4.3 3B（Q4_K_M）。
- 深色模式下开屏改成黑底。
- 高通手机用 GPU 跑模型时，KV 缓存自动用 F16，避免设成量化 KV 后变慢或闪退。

## 3.5.2

- 长按主页左上角的菜单按钮（或按住往下拉），会掉出一个快捷胶囊：切换最近的对话、开无痕模式（这段对话不保存）、分享、重命名或删除当前对话。
- 聊天记录标题旁会显示你正在看的那天的日期，滑动时数字会跟着跳；回收站不再单独弹窗，点一下按钮记录列表就切换成回收站，可恢复或彻底删除，再点一下切回。
- 「监控」卡变得更小巧，旁边的搜索和新对话不会再挤到换行；按钮和卡片的颜色跟着你选的主题配色走，夜间也一样。
- 去掉了印地语界面，现在支持 6 种语言；之前选了印地语的会自动换成系统语言或英语。
- 侧边栏聊天记录快速滑动时，文字不再变淡或变成一片空白，「今天」「昨天」等分组标题也能正常看到；打开侧边栏时记录马上就在。

### 3.5.2 第 1 包（3050201）

- 版本：RJ 12-11 21:05 定 3.5.1 封在第 4 包（3050104）不再加，开 3.5.2（versionCode 3050201）。更新说明重新拆分：3.5.1 留便当格侧栏、I-029 落点与标志渐变、鸢尾花彩蛋、监控卡 + 搜索 / 新对话卡、开屏动画开关、「此次更新」延后、聊天记录滚动条（5 条：b351_n1、b351_n2、新 b351_n10（只讲开屏开关）、新 b351_n11（落点 + 渐变 + 鸢尾花）、b351_n5）；3.5.1 第 3、4 包的白话条目（6 种语言、日期跳字 + 回收站原地切换、监控卡变窄 + 按钮跟主题色、侧栏减负）挪到 3.5.2，加上本包 I-048、I-049 续（5 条：新 b352_n1、b351_n7、b351_n8、b351_n6、新 b352_n2）。「此次更新」弹窗按 versionName 取首条，升到 3.5.2 只显示 3.5.2 这 5 条。b351_n3 / n4 / n9 不再被引用（资源暂留）。下面 3.5.1 第 3、4 包的技术记录不动（代码确实在那两个提交里）。
- I-048 ☰ 下拉胶囊（新文件 ui/chat/MenuCapsule.kt 界面、MenuCapsuleLogic.kt 纯逻辑）：主页顶栏 ☰ 换成 MenuCapsuleButton（外观同 FloatingIconButton）。点一下（未超 touchSlop、长按超时前松手）仍开侧栏；长按到时、或按住向下拖超过 touchSlop（以向下为主），震一下并从按钮下方 8 dp 掉出竖向圆角胶囊（宽 236 dp、行高 48、圆角 30 = 两头半圆，根 Box 覆盖层，背后压暗浅 14 % / 深 30 %，从 ☰ 处 scaleY 0.4 / scaleX 0.85 用 Bouncy 弹簧长到 1；系统关动画（LocalReduceMotion）直接出现）。手指不松继续滑：滑过哪个可用行就主题主色高亮（删除行红色高亮）并轻震，松手执行；没碰过任何行就松手 → 胶囊留着变点选模式；碰过又移开再松手 → 收起。点选模式下点行执行、点外面 / 返回键收起。内容只管当前对话：① 最近 3 个对话（除当前外按更新时间取 3 个，点了切过去）② 无痕模式开关 ③ 导出 / 分享当前对话（Markdown，走系统分享，用内存里的对话，无痕的也能分享）④ 重命名（输入框）⑤ 删除（确认框，进回收站；无痕对话直接丢弃）。屏幕上是空的新对话时 ③④⑤ 置灰；回复进行中不能新开无痕（②置灰，已在无痕时仍可关）。颜色：底 = 侧栏便当格卡片色（跟日夜 / 风格 / 配色），高亮 = AccentFill 主题主色。读屏：☰ 有「打开侧栏」与长按「快捷操作」两个动作。
- 无痕模式（ChatViewModel）：incognitoId（同时最多一个）。保存的两道口（save() 与保存队列）都按 IncognitoRule.blocksSave 挡掉，所以不进侧栏、不进回收站、不进消息搜索。开：当前对话有内容就先新开一个空对话再标记，并在输入框上方提示「已开启无痕：这段对话不会保存，切走或退出 App 后就没了」；顶栏下方一枚强调色胶囊「无痕模式 · 不保存记录」，点它关闭。切走（新对话、打开别的对话、搜索命中跳转、删除）或关闭：停掉回复并等它结束、标记已删除、清排队消息、附件与计划，内容丢弃，有内容时 Toast「无痕对话已丢弃」；从胶囊 / 标识关闭且有内容时先确认。进程结束内容自然没了（只在内存里）。删除全部对话时一并退出无痕。
- I-049 续（RJ 12-11 21:04 真机录屏：快速滑动时整屏空白或文字很淡再慢慢淡入、分组标题看不见）：根因是列表行的 animateItem 淡入 / 淡出——LazyColumn 只给首个可见行附近一段算 key 映射，一下滑远（快速甩、拖滚动条 scrollToItem）时，新进视口的行被当成「新增」从透明淡入，滑出去的行被当成「删除」留在原位淡出，叠出空白 / 淡灰字，分组标题同样被淡掉。改：聊天记录与回收站列表的 animateItem 改为 fadeInSpec = null、fadeOutSpec = null，只留 placement（增删 / 拖动排序时的位移）；新增 DrawerListMotion（FADE_ITEMS = false）。行和分组标题是普通 Text，同步直接画；key（对话 id / h-分组名 / m-命中）与 contentType（标题 0 / 对话 1 / 命中 2，回收站 0/1/2）不变。日期跳字仍只在顶部那条的「日」变化时重组那一个小组件（derivedStateOf），不重组列表。没有加「预合成屏外几行」：Compose 1.7 默认已预取滑动方向的下一行，改预取策略要用实验 API，先不动。
- 新增 V3050201Test（加进 runtests.sh）；V300ReleaseTest / V310Test 首位改 3.5.2，3.5.1 各包测试改为按版本号查 3.5.1 那条、版本号 ≥ 本包。

## 3.5.1

- 侧边栏换了新样子：搜索、新对话、聊天记录和常用工具分成一块块圆角卡片，一眼就能找到；聊天记录多了也能上下滑，右边有滚动条；本地 API 挪到了「设置」里。
- 侧边栏左上角新增「监控」卡，随时看 CPU、内存和模型状态；记忆设置在「设置 › 上下文、记忆和知识库」。
- 「设置 › 外观」里可以关掉开屏动画。
- 开屏动画落到主页时不再跳一下，标志的颜色和桌面图标统一成同一种渐变；主页彩蛋那句改成「IRIDIS 是鸢尾花的意思」。
- 「此次更新」改为等开屏动画结束后再弹出，不再和开屏挤在一起。

> 3.5.1 第 3、4 包的白话条目（6 种语言、日期跳字、回收站原地切换、监控卡变窄、按钮跟主题色、侧栏减负）已归到 3.5.2（RJ 12-11 21:05）；技术记录仍在下面对应的包里。

### 3.5.1 第 4 包（3050104）

- I-044（RJ 12-11 20:21 新说明，取代竖胶囊方案）：聊天记录卡标题行「聊天记录」右边、回收站按钮左边显示列表顶部那条对话的日期（新文件 ui/chat/DrawerDates.kt）。每行的「日」在数据变化时一次算好（keysFor，标题行取下面那条、搜索命中取前一条），滑动时按 firstVisibleItemIndex 查表 + derivedStateOf，日期变了才重组这个小组件；文字用现成 RollingText 跳字（只滚变了的数字）。写法：简繁中 / 日「M月d日」、跨年「y年M月d日」；英「MMM d」/「MMM d, y」；德「d. MMM」/「d. MMM y」；西「d MMM」/「d MMM y」（java.time，按 lang_code 选 Locale）。列表在最顶显示第一条的日期；没有记录不显示；回收站模式按删除时间同样显示。
- I-045 回收站原地切换：删除 TrashSheet.kt（弹窗）。回收站按钮变开关：点了标题变「回收站」、按钮主题主色底白图标（选中态，读屏「已打开」），列表原地换成回收站记录（TrashList：第 0 行保留天数提示 + 清空（确认框），每条标题、几天后删除、恢复 / 彻底删除图标按钮）；再点 / 返回键 / 关侧栏切回。进回收站时退出多选；搜索框同样筛回收站标题。按钮只放图标 + 条数，标题行放得下日期。
- I-046 第一行比例：监控 : 右卡 1.15 : 1 → 0.82 : 1（304 dp 抽屉约 121 / 147 dp）。右卡：新对话图标 32→28 dp、条上用短字 drawer352_new（德「Neu」、西「Nuevo」、日「新規会話」，读屏仍念完整「新对话」），搜索占位用 drawer352_search（英「Search」、德「Suchen」、西「Buscar」）且改为单行 FitText（以前长语言占位字会换成两行）。监控卡：标题行（API 运行时加「API」+ 状态点）+ CPU / 内存 / 模型三行（生成中并进模型行前缀），去掉「空闲」行，左右内边距 12→10 dp；读屏文字仍是完整读数。
- I-047 主题主色：新增 ui/theme/AccentFill.kt——纯色底取 Iris.colors.accent（外观 › 配色 当前那套，浅 / 夜各一档），白字对比度 < 4.5 时同色相按比例压深直到 ≥ 4.5（默认配色 #0D84FF → #0B74E0）。DrawerBento.accentSolid 改走它，去掉 ACCENT_LIGHT / ACCENT_DARK / DEFAULT_ACCENTS（不再写死 #5B6FF5）；监控卡、新对话图标、滚动条、回收站选中态都用它。悬浮球底改 AccentFill.onWhite(当前主题主色)，换配色 / 深浅色即时生效。档位滑条、文件卡片本来就取主题色，未改。App 里没有系统动态取色（Material You），「主题色」= 所选配色的主色。品牌标志 / 开屏渐变不动。
- I-049（RJ 20:21：打开侧边栏聊天记录好久才出、滑动卡）：代码里未找到确定的单一根因（对话索引在 App 启动时就读进内存、侧栏内容常驻组合），做了这些减负：① 监控采样挪进 MonitorCard 自己，读数变化只重组这张卡（以前每 1.5 s 重组整个侧栏连同列表），并等抽屉停稳 350 ms 再开始采样，上次读数保留；② 滚动条的「是否在滚 / 在拖」抽成 DrawerScrollbarOverlay，侧栏顶层不再读 isScrollInProgress（以前每次开始 / 停止滑动都重组整个侧栏）；③ 分组改批量 Format.dateGrouper（分界 / 文案只算一次、共用一个 Calendar），与 dateGroup 结果一致；④ 日期跳字查表 O(1)，只在「日」变化时重组。JVM 基准见 V3050104Test 输出（5000 条分组 + 每行日期一次算完、每帧查表的耗时），非真机数据。
- 更新说明新增 b351_n7–n9（6 语言）；新增 V3050104Test；V3050101Test / V3050102Test / V3050103Test 随新设计同步（强调色断言、回收站接线、监控卡采样位置、滚动条位置、条数上限）。
- I-048（主页左上角按钮长按下拉胶囊）未在本包，排下一包。

### 3.5.1 第 3 包（3050103）

- 去掉印地语（I-037，RJ 同意；德语保留）：界面语言 7 → 6 种（简中、繁中、英、日、德、西）。删除 res/values-hi、locales_config.xml 的 hi、语言选择里的「हिन्दी」、回复语言提示里的 Hindi；语言列表移到 I18nPure.LANGS（I18n.LANGS 读它）。原本没有 resConfigs / localeFilters，未新增。
- 平稳回落：启动时 I18n.init 先跑 dropRemoved → I18nPure.fallbackFor。选过印地语的：系统首选语言是支持的 6 种之一 → 改为跟随系统；系统首选是印地语、后面有支持的 → 那一种；都没有 → 英语。跟随系统、但系统首选是印地语的手机同样改到后面第一个支持的语言或英语（否则界面会掉回默认简中）。安卓 13+ 改 LocaleManager 应用语言，12 及以下改本地设置；全程 runCatching，出错就不动、不崩。其它不支持的系统语言（如法语）行为不变。
- 更新说明新增 b351_n6（6 语言）；addstr2.py 改为 6 种语言；新增 V3050103Test（语言列表不含 hi、资源与 locales_config 一致、回落规则），旧测试的语言目录列表去掉 values-hi，V3050101Test / V3050102Test 放宽到本包。

### 3.5.1 第 2 包（3050102）

- 侧边栏第一行改版（RJ 12-11 18:58）：右上「我」格换成「监控」卡并与「搜索 / 新对话」卡左右互换——监控卡在左、略宽（宽度比 1.15 : 1，304 dp 抽屉里约 143 / 125 dp），仍是 24 dp 圆角便当格。监控卡（新增 ui/chat/DrawerMonitor.kt）显示：应用 CPU（只本进程：PerfSampler，进程 CPU 时间差 / 墙钟 / 核数，全核 = 100 %；安卓 8 起读不到整机 /proc/stat，所以标签写「应用 CPU」）、内存（本应用 VmRSS + VmSwap / 设备剩余 availMem）、当前模型（已加载名 / 加载中 / 未加载）、生成中 / 空闲（本地 API 运行时加「· API」），右上状态点（生成或加载中白点闪、就绪绿点、未加载暗点）。只在抽屉打开时采样（打开即读内存，1 s 后出第一个 CPU 读数，之后每 1.5 s），关上即停，采样在 IO 线程。点监控卡 → 设置 › 性能与资源。原「我」入口（上下文 · 记忆 · 知识库）在设置首页「上下文、记忆和知识库」（原本就有）。
- 按钮纯色（RJ：渐变塑料、有 AI 味）：监控卡与新对话小图标底改纯色——默认配色浅色 #5B6FF5、夜间同色系 #4C5FE6（白字 5.1:1）；樱花等带色配色用自己的强调色。悬浮球底改纯 #5B6FF5（白标志不变）；档位滑条填充改纯强调色；文件「卡片堆」视图的卡片底改纯色淡染。品牌标志本身（开屏、主页 / 欢迎页标志 ic_iris_mark_lm、字标彩色 I）的蓝青渐变和桌面图标不动；主题背景 / 玻璃质感 / 遮罩 / 加载闪光 / 配色色板 / 语音球的渐变不属于按钮，保留。
- 开屏动画开关：设置 › 外观（灵动岛、闲时短句下面）新增「开屏动画」（默认开，7 语言 splash351_*）；关掉后冷启动直接进主页（只剩系统白底开屏）。
- 「此次更新」延后：不再挡住开屏飞入（SplashHandoff.blocked 去掉 notesUp，标志照常飞到主页），等开屏完全结束、标志落位后再等 400 ms 用底部面板滑入；没播开屏（关了开关、系统减少动画、非冷启动）时从主页出来 600 ms 后弹（UpdateNotes.notesDelayMs / notesMayCountdown / playSplash）。
- 聊天记录区域（RJ 12-11 19:05：记录多时划不动）：列表视口在卡片里高度受限（weight 1、宽度撑满、clipToBounds），NestedScrollConnection 吃掉滚到头剩下的位移和速度、不外传给抽屉；右侧加 3 dp 细滚动条（主题强调色，静止 55 %、滚动 / 拖动时 90 % 不透明，最短 28 dp，只在内容超出视口时画，绘制阶段读位置不触发重组）；右侧 20 dp 条带竖拖可直接拖滑条，点按仍落到行上。
- 更新说明：b351_n1（加滚动条）、b351_n2（「我」→「监控」）改写，新增 b351_n4、b351_n5（7 语言）；新增 mon351_*；新增 V3050102Test，V3050101Test 随新设计同步。

### 3.5.1 第 1 包（3050101）

- 侧边栏便当格（I-034 第 2 项「侧边栏 UI」，RJ 12-10 草图）：新增 ui/chat/BentoDrawer.kt（DrawerBento 常量与纯函数、bentoColors、bentoCard、drawerTap）。浅色默认配色底 #F4F4F5 + 白卡、无描边、极淡阴影（10 dp，α 0.05，夜间无阴影）；外卡圆角 24 dp、内边距 8 dp、内部条 / 方块 16 dp（同心）、格间距与边距 12 dp。从上到下：左宽卡（搜索对话 44 dp + 新对话 44 dp，新对话带品牌渐变小方块）+ 右窄卡「我」（88 dp 宽，品牌渐变 #5B6FF5→#1FA8E8 底、头像、名称，点开上下文 · 记忆 · 知识库，Route.MEMORY）；聊天记录大卡（标题行「聊天记录」+ 回收站入口；列表、点开、长按多选、拖动排序、搜索消息命中、分享 / 重命名 / 置顶 / 删除、回收站全部保留）；工具底卡横排 4 个圆角方块：生图、工具箱、文件、设置。多选时：标题行原位换成多选栏，工具方块原位换成置顶 / 分享 / 重命名 / 删除，第一行变淡且点不到，各格高度不变。夜间：当前风格深色底 + 深灰卡，同样结构；樱花等带色配色用该配色自己的底色、卡片色和强调色（渐变为强调色→提亮 28%）；简约 / 经典两种风格都按主题色取值，自定义背景时抽屉仍不透明。
- 「本地 API」不再单独占侧栏一格：入口在「设置 › 本地 API」（原本就有，带运行状态和端口）；API 运行时侧栏「设置」方块挂绿点（读屏：API 运行中）。新手引导「快捷入口」文案同步改（tour253_drawer_b，7 语言）。
- 所有便当格可点元素（工具方块、新对话、「我」）沿用 3.3.6b 的 Initial 阶段点按判定（抽成 drawerTap），抽屉开合动画中也点得到。mini 条胶囊未改。
- I-029 开屏→主页：① 飞入落点改为每帧现读主页标志的实际位置（SplashHandoff.targetCoords / liveTarget），不再在起飞时定死——原来主页同时从下方 12 dp 上移，定死的落点最后一帧差 12 dp，主页标志「瞬移」；② 横纵分别按 MARK_KX / MARK_KY 缩放、纵向中心按高度算；③ 颜色：开屏收尾由「收成单色 #5B6FF5」改为交叉淡入桌面图标同款 LM 渐变（108 视口 (32,33)→(76,75)，SrcAtop），主页空状态与欢迎页标志改用新 drawable ic_iris_mark_lm（同一渐变按视口换算），落位那一帧颜色、位置、大小一致。字标彩色 I 的渐变同步换成 #5B6FF5→#1FA8E8（原 #5660F0→#18B4D2）。悬浮球（白标志 + LM 底）与通知小图标（系统着色）保持单色 ic_iris_mark。
- 空状态彩蛋（连点标志 7 下）那句「IRIDIS 是虹膜的意思」改为「IRIDIS 是鸢尾花的意思」，并做成 7 语言字符串 b351_iris_flower（原来只有简中有这句）（RJ 12-11）。
- 更新说明 b351_n1–n3、侧栏 b351_history / b351_me / b351_me_sub（7 语言）；新增 V3050101Test；V300ReleaseTest / V310Test 首位 3.5.1；V3030501Test、V3030602Test 与 3.5.0 两包的测试（V3050002Test、V3050001Test）随新设计同步。

## 3.5.0

- 换上新图标：桌面图标统一为新的浅色混色款。
- 新的开屏动画：打开 App 时，标志的十块图形旋转收拢、由虚变清，约 1.1 秒收好。
- App 内各处换成新标志。
- 设置里的「应用图标」切换已去掉，桌面图标只保留一种；之前选过其他图标的会自动换成新图标。
- 开屏动画收好后，标志直接飞到主页的位置，衔接更顺；主页上的标志也放大了一些。

### 3.5.0 第 2 包（3050002）

- 桌面图标：自适应图标前景 / 背景换成 LM 浅混色款（前景渐变 #5B6FF5→#1FA8E8，背景 #F4F2FF + 浅光晕，取自图标工程 成品/A-v4/android/A-LM）；单色（themed icon）、ic_launcher / ic_launcher_round、三个 activity-alias 不变。
- 开屏提速：所有时间 ×0.8——每块 1150→920 ms，顺时针错开 0–64 ms、内圈 +32 ms，渐变转动 1040 ms，560–1040 ms 收成 #5B6FF5，光晕 800 ms 起 480 ms 退；收拢 1400→1120 ms。
- 开屏→主页改为共享元素式交接（去掉 200 ms 整体淡出）：收好后 350 ms（cubic-bezier(0.3,0,0,1)）标志缩小并移到主页空状态标志的位置与尺寸，白底同时退掉、主页从下方 12 dp 上移到位；主页标志在开屏期间不画（SplashHandoff.active），落位同一帧开屏撤掉、主页标志接上，不重叠。主页不是空状态、或压着新手引导 / 此次更新 / 崩溃提示 / 欢迎页时，标志原地缩到 0.6 同时淡出。标志 108 视口 ↔ ic_iris_mark 65.73 视口按两份 pathData 逐点拟合换算（误差 < 0.006）。总时长 1600→1470 ms。
- 主页空状态标志 44→62 dp（×1.4），与问候语间距 24→28 dp。
- 关于页：去掉第 1 包加在字标上方的标志，恢复只有字标（连点 7 下彩蛋只转字标）。
- 更新说明 b350_n1–n3 改写、新增 b350_n5（7 语言）；新增 V3050002Test，V3050001Test 同步。

### 3.5.0 第 1 包（3050001）

- 品牌（I-028）：图标定稿 A-v4（主色 #5B6FF5，refine2 0.12 1.3 1.03 1.35 + loosen 0.92 0.7），只留 W / K / LM / DM 四款（去 SP）。
- 桌面图标：自适应图标前景 / 背景 / 单色（themed icon）换成 DM 款（前景渐变 #6E80FF→#2DB8F2），新增 ic_launcher_round；删夜色 / 极光两套 mipmap 与 drawable、设置「应用图标」切换（AppIcons、AppIconPicker、v311_icon* 7 语言）。manifest 三个 activity-alias 保留、都指向 @mipmap/ic_launcher，老用户启用中的入口不变、不丢。
- 开屏：系统 SplashScreen 只给白底（无图标、无字标；夜间也白底），首帧起由 Compose 画 variant10d（ui/splash/SplashSpec + IridisSplash，参考 vL.py）：十块从 2.3 倍、外圈 +70° / 内圈 -70° 收拢，顺时针错开 0–80 ms、内圈 +40 ms，cubic-bezier(0.3,0,0,1)，每块 1150 ms；透明度随自身进度、RenderEffect 模糊 15→0（480 px 参考）；渐变 #A88CFF→#6A86FF→#3FC2F2→#9C8BFF 整体转 200° 后 700–1300 ms 收成 #5B6FF5；淡光晕 1000 ms 后退；1400 ms 后 200 ms 淡出。只在冷启动播一次（SplashGate），系统「移除动画」时不播。删 iridis_splash_anim.xml（旧 AVD）、iridis_splash_branding.xml（日 / 夜）。
- App 内标志：ic_iris_mark（欢迎页、对话页空状态、悬浮球、悬浮窗通知）、ic_stat_iris（通知栏）换新形状；欢迎页 / 对话页 / 关于页标志单色 #5B6FF5（关于页新加，彩蛋时随字标一起转；第 2 包已去掉）；悬浮球底色改 #5B6FF5→#1FA8E8。字标未改。
- 版本 3.5.0 / 3050001；新增 V3050001Test；更新说明 b350_n1–n4（7 语言）。

## 3.4.6

- 精简掉用不上的功能和设置，安装包更小。
- 界面风格「液态玻璃」已移除，选过它的会自动换成「简约」。
- 天玑手机的 NPU 入口已移除；之前下过的 NPU 版模型会标明不能用，可直接删除。

### 3.4.6 第 1 包（3040601）

- 死功能清理第二批（I-027）：
  - D-02 天玑 NPU：删下载页 4 张「（NPU）」卡（RecommendedCatalog mtkGemma / mtkQwen3、onlySoc、deviceSoc）、设置里联发科 NPU 运行库一节与其它联发科机型的提示、下载页底部 v342_mtk_note；删 MediaTekNpuRuntime、assets/npu/libLiteRtDispatch_MediaTek.so、full 清单里的 NeuroPilot uses-native-library、NpuVendor、NpuIds.mediatekNpu / MEDIATEK_NPU；EngineFactory.npu 只给高通运行库。已下载的天玑 NPU 版模型（.litertlm 带 _mtXXXX）：模型列表标红「天玑 NPU 已移除，此模型无法使用，可删除」并禁用加载，后端三项全灰，加载时报同一句（b346_mtk_gone）；启动时删 files/npu/mtk-* 旧运行库副本。
  - D-04 液态玻璃风格：删外观选项与 IrisStyle.LIQUID、GlassSurface / Glass 的液态分支与 liquidEdge；设置迁移 uiStyle "liquid" → "soft"（AppSettings.migrated，IrisStyle.REMOVED_LIQUID）。
  - D-05 特色模型 5 条（3D Coder、Hy-MT3、Bonsai 2B/4B/9B）及 CODER_* / HYMT3_* 常量（Section.FEATURED 与 demoPrompt 保留；TranslateCore 的 HyMt 模板保留）。
  - D-06 按住说话：VoiceModeSwitch、VoiceController.pttPress / pttRelease / pushToTalk、PttAudio、voicePushToTalk、setVoicePushToTalk。
  - D-07 语音对话条：VoiceTapStyle、VoiceBar / VoiceBarLayout、VoiceSecondTapCatcher、ChatScreen 的 voiceBarNow / 二次点击、voiceCallBar。
  - D-08 翻译草稿：Composer 的 onTranslateDraft / onUndoTranslate / 「翻译中」条、ChatScreen 的 draftJob / draftOriginal、TranslateText.DRAFT_*。
  - D-09 生图：删 SD15_MNN 与 Backend.MNN_CPU 各分支（MNN_REPO / MNN_REV / mnnUrl 仍给 QNN 分词器用，保留）；删 Anything V5（ANYTHING_V5、LEGACY_IDS、LD_REPO）。旧目录 sd15-mnn / anima-turbo / anything-v5-qnn 在存储页并为「已下架的生图模型」一行可删（b346_img_retired / b346_img_retired_delete）；选过 Anything V5 的生图页回落 SD1.5。
  - D-10 GGUF 引擎选择：删 EffectiveModelConfig.engine 及其读取；ModelOverrides.engine 与 AppSettings.ggufEngine 只留给迁移读旧值。
  - D-11 推荐目录残留：OPUS、spark / lms35 / lms3 / gguf / opus、REAP_*、LFM_REPO、MINICPM5_REPO / Q4_BYTES / LCO_NAME。
  - D-12 QuickNav FLOATING / GUIDE / DOWNLOADS、悬浮窗 Mode.SEARCH、ToolboxPage.onOpenImageGen。
  - D-14 未引用字符串（含 D-01 / D-13 留下的）7 种语言一起删，未用 drawable 删除。
- 版本 3.4.6 / 3040601；新增 V3040601Test；更新说明 b346_n1–n3（7 语言）。

## 3.4.5

- 输入框旁的「+」改成竖排小菜单，只留拍照、照片、文件三项。
- 设置里「关于与调试」重新排序，开源组件默认收起，页面底部更简洁。
- 「测最快配置」等换回原设置后才显示结果，结果框的按钮不再失灵。
- 「一键清理」会先确认，并且不会删掉正在使用的内容。
- 用「直接使用」添加的模型，重装 App 并授权后会自动找回。
- 上下文设得较小时，Edge0 模型不再加载失败。
- 加载前的内存估算更准：用 GPU 时不再把模型算两份，Edge0 不再误报；关掉「风险提示弹窗」后也不再显示内存提示。
- 修了几处问题：生图不再打断正在进行的回复，上下文与内存提示更准（点「仍要加载」后不再重复提示），分卷模型显示完整大小，关掉风险提示后智能体生图也不再被拦。

### 3.4.5 第 4 包（3040504）

- 自查 Bug（I-026）：C-01 生图页用 SD.cpp / QNN 生成前，文本模型正在回复（聊天 / 智能体 / 本地 API）就不卸载、提示「正在回复，停止后再生图」（ImageGenGuard，新文案 b345_ig_chat_busy）；C-02 内存不够时只对 GGUF、MNN 缩上下文，LiteRT（GPU/NPU）、QAIRT、Edge0 不缩，只在真的变小时提示（EngineCtx.canShrink / cutNotice）；C-03 内存预检按引擎实际上下文估（MNN ≤32768、QAIRT / LiteRT NPU 固定、GenieX GGUF ≤131072、Edge0 ≥4096），MNN / GenieX / LiteRT NPU 回报 trainContextLength，上下文面板不再列无效选项；C-04 智能体与本地 API 的 SD.cpp 生图按「风险提示弹窗」开关跳过内存预检，内存不够的报错不再提页面按钮（b345_ig_lowmem_api）；C-05「直接使用」/ 根层分卷 GGUF 第一卷把其余分卷大小算进去（GgufFolder.splitSiblings）。C-06 在「内存可能不足」里点「仍要加载」后按原上下文加载、不再重复同一条内存提示（EngineManager.load(userConfirmedMemory) → loadLocked(memConfirmed)；EngineCtx.shrinkOnLoad / warnOnLoad）。
- D-03：MNN 后端里 NPU 灰行文案改为中性说法。
- 死功能清理第一批（I-027）：删「顶栏按钮底色」开关与 topBarCapsules 字段（D-01）；删只写不读的 liquidGlass 字段（液态玻璃风格本身保留，D-04）；删无人调用的 SettingsViewModel.deleteAllConversations、ChatViewModel.quickPhoneCommand、GenieXSection 外壳、SoftKit.kt（HeroCard / HeroStatus）、Kotlin 侧未用 JNI 声明 nativeScale / nativeEmbedDim（D-13）。其余（D-05、D-06、D-09 SD1.5 CPU、D-10、D-11、D-12、D-14）排 3.4.6。
- 版本 3040504；新增 V3040504Test（C-01~C-06 各一项 + 清理检查）；V3040501Test 内存提示断言改走 EngineCtx.warnOnLoad；V1141Test、V178Test 去掉已删字段；更新说明 b345_n8（7 语言）。

### 3.4.5 第 3 包（3040503）

- 内存预检（I-025）：MemoryPreflight.need / needMoe 不再给 GPU 额外加一份权重（Adreno 与 CPU 共用内存；Qwen3.5 9B MNN 6.78 GB 原估 16.1 GB），提示去掉「改用 CPU」；EDGE0 跳过预检（专家从存储流式读取，原估 27.5 GB，并触发 3.4.1 上下文缩短到 4096 以下 → I-024）；加载时内存提示受「风险提示弹窗」开关控制。V2214Test 相应改期望；V3040501Test 加 1 项；更新说明 b345_n7。

### 3.4.5 第 2 包（3040502）

- Edge0 加载（I-024）：edge0-infer 默认预填块 4096，上下文小于它时 resolve_prefill_chunk 报「Prefill chunk is outside context capacity」。Edge0Support.loadContext：传给原生的上下文 <4096 抬到 4096（≤0 仍交引擎默认）；更新说明 b345_n6；V3040501Test 加 1 项。

### 3.4.5 第 1 包（3040501）

- 附件（I-014）：「+」改为竖排小菜单（拍照 / 照片 / 文件），去掉翻译草稿入口。
- 设置页「关于与调试」：自上而下 诊断 → 新手引导 → 更新历史 → 关于 IRIDIS；去掉底部版本号与标语；开源组件默认折叠（新文案 v345_oss_count）。
- 测最快配置（I-018）：恢复原设置期间显示「正在恢复原设置…」，恢复完才弹结果框；「应用」等测速结束再写入；结果框可关闭。
- 一键清理（I-019）：先弹确认（v345_clean_all_confirm）；保护 kvprefix、les、imagegen-out、api-images、camera、gui；生成中跳过临时缓存；无全部文件访问或模型加载中不判孤儿模型缓存。
- 直接使用（I-021）：登记路径另存 下载/IRIDIS/.model-links，重装并授权后读回，已有记录不覆盖。
- 版本：3.4.5 / 3040501；新增 V3040501Test；V300ReleaseTest / V310Test 首位版本改 3.4.5；更新说明 b345_n1–n5（7 语言）。

## 3.4.4

- 对话页顶部和底部的模糊过渡更自然，不再有一道分界线。
- 重装 App 后，之前下载的模型授权后就能继续用，不用重新下载。
- 删除全部对话后，旧对话不会再自己冒出来；从回收站恢复也不会覆盖新消息。
- 「测最快配置」中途停止或出错后，会自动换回原来的模型和设置。
- 内存较小的手机用 SD1.5 等单文件模型生图时，内存不够会先提醒，也可以选择仍然生成。

### 3.4.4 第 1 包（3040401）

- 边缘模糊（I-013）：EdgeFade 去掉 clipRect 硬切，清晰层 ×(1−w)、模糊层 ×w，w 由 blurWeightAt（smoothstep）从渐隐区内沿 0 升到屏幕边缘 1；BLUR_DP 3 → 4，新增 BLUR_START=0、blurStops；仍只在 API 31+ 且非生成中开模糊。
- 重装后模型不显示（I-007）：Android 11+、无全部文件访问、共享目录 下载/IRIDIS/models 存在但未列出模型时，模型页显示授权卡片（复用 openAllFilesAccess，ON_RESUME 刷新时重判）；新文案 3 条（7 语言）。「直接使用」登记的路径存 SharedPreferences（allowBackup=false），重装后仍需重新导入。
- 删除全部对话（I-015）：改由 ChatViewModel.deleteAllChats()：清待发队列 → 停生成并等待（最多 3 s，超时取消）→ 记下全部 id，此后这些 id 的保存一律丢弃 → 清空当前对话 → 全部进回收站；restore() 遇同 id 改用新 UUID，不覆盖。
- 测最快配置（I-016）：恢复时被测模型仍加载着才 reload()，否则 engine.load(prev)；测速前写标记文件，正常结束写回原设置并删标记，启动时发现标记则写回原设置。
- 生图内存预检（I-017）：权重累加 diffusion、model、vae 中非空项（低内存模式不计 VAE），空路径按 0 计，不再 File(root, "")；NPU 路径预检与提示同步。文本编码器（llm、clip、t5）仍不计入（GPU 模式下留在 CPU、按需读文件）。
- 版本：3.4.4 / 3040401；新增 V3040401Test；V300ReleaseTest / V310Test 首位版本改 3.4.4；V3040001Test 测速恢复断言接受 endTune。

## 3.4.3

- 存储页「删除全部对话」改为全部移到回收站，30 天内可以恢复。
- 去掉了思考过程旁边的「关闭思考」，开关思考仍在输入框旁。
- 对话页顶部的按钮和文字放大了一些，更好点。
- 顶部「模型」「角色」按钮去掉了下拉小箭头，看起来更简洁。
- 修好了切换对话时，新旧消息叠在一起显示的问题。

### 3.4.3 第 1 包（3040301）

- 删除全部对话：StorageViewModel.deleteAllHistory 改为 ConversationRepository.deleteAll(permanent = false)（与单条删除一样进回收站，可在侧栏 TrashSheet 恢复 / 彻底删除 / 清空；附件仍被回收站里的对话引用，不再一起删）；确认框由输入「删除」解锁的 StrongWipeDialog 改为普通 ConfirmDialog，新文案 v343_wipe_title / body / go / done，行副标题 v343_wipe_sub（7 语言）；行可用条件改为有对话。3.3.5–3.4.2 的永久删除撤回。
- 去掉思考块标题旁的「关闭思考」：删 LocalThinkOff（MessageItem）及 ChatScreen 的 thinkOff 提供；v342_think_off 文案保留未用。V3040201Test 相应放宽。
- 对话页顶栏：IrisDimens.topBarControl 40 → 46 dp（只有对话页顶栏用）；新增 topBarIcon 23 dp / topBarAvatar 32 dp（×1.15），FloatingIconButton 加 iconSize 参数；IrisType.pillTitle 14 → 16 sp（只有顶栏胶囊用）；顶栏行高 topBarHeight + 8 → + 14 dp，列表 / 空状态的上边距照旧跟着测得的 topBarHeight。胶囊展开面板（MorphPanel）照旧从胶囊高度插值到 52 dp 标题行。
- 模型 / 角色胶囊去掉 KeyboardArrowDown 尖头（展开面板标题行同步去掉），右侧改为与左侧相同的 hPad。
- 切换对话新旧消息叠在一起：LazyListState 改为 rememberSaveable(ui.conversation.id, LazyListState.Saver)（换对话即换新状态，旧条目的淡出 / 位移动画不再和新对话同屏）；atBottom 的 derivedStateOf 改为 remember(listState)（原先一直读第一个 listState），生成中跟随滚动循环 LaunchedEffect 加 listState 键。
- 版本：3.4.3 / 3040301；新增 V3040301Test；V300ReleaseTest / V310Test 首位版本改 3.4.3。

## 3.4.2

- 下载页按你手机的内存和芯片，标出「适合你的手机」的模型；天玑手机附一句说明。
- 思考过程旁边可以直接点「关闭思考」；还没装语音时点朗读，会带你去下载。
- 生图新增 Stable Diffusion 1.5，老一些的手机也能用。
- 导入单个生图模型文件时，缺的配套文件会自动下载补齐。
- 存储页新增「一键清理」：清掉没用的缓存和下到一半的文件，不动模型和聊天。
- 导入模型文件夹时可以「直接使用」，复用别的 App 下好的模型，不再复制一份。

### 3.4.2 第 1 包（3040201）

- 按机型推荐：DeviceRecommend.budgetBytes（总内存 × 旗舰 40% / 中端·未知 30% / 入门 20%）与 suits（运行所需在预算内且 ≥ 预算 1/5）；下载页聊天类卡片（CHAT / FEATURED）标「适合你的手机」；「为本机推荐」说明在天玑机型后补一句（CPU / GPU 跑、不用 NPU）。不做天玑 NPU。
- 入口：思考块标题旁「关闭思考」（LocalThinkOff，模型支持且思考开着、非生成中才显示，点了等同输入框思考开关关闭）；点朗读但没有语音合成模型 → IrisDialog「去下载」打开设置 › 语音（系统 TTS 不可用仍是原提示）。
- 生图：新增 SD15_GGUF（second-state/stable-diffusion-v1-5-GGUF rev 031b5f5d，Q8_0 1 763 578 176 B，CreativeML OpenRAIL-M 允许商用、附使用限制；单文件含 CLIP / VAE，sd.cpp GPU Vulkan → CPU），给 8 Gen 2 以下跑不了 NPU 版的手机；导入：Z-Image / FLUX.2 单文件缺文本编码器 / VAE 时不再报错，记下内置模型的同一路径，ImportedImage.toModel 的下载清单带上缺的文件（ImportParts），下载时自动配齐。
- 存储：一键清理（未完成的下载、无主缓存（加载中跳过）、临时缓存与日志、没被消息引用的附件；不动模型 / 聊天 / OpenCL 缓存）；各模型占用沿用原列表。导入模型文件夹：有全部文件访问且在手机存储里 → 先问「直接使用 / 复制一份」，直接使用把文件夹两层内的 GGUF 全部记为原文件（ModelLinks.folderGgufs + ModelRepository.linkAll，重名跳过），不复制。
- 版本：3.4.2 / 3040201；新增 V3040201Test；V300ReleaseTest / V310Test 首位版本改 3.4.2。

## 3.4.1

- 修好了模型回答一直是「HHHH…」乱码的问题，不用再手动清除 App 缓存。
- 修好了生图模型（FLUX.2 Klein、Z-Image Turbo 等）下载到 90% 多卡住、提示换源重试的问题。
- 内存不够时自动少记一些上下文；回答途中内存快用完会先停下，不再整个闪退。
- 自己下载或改过名的模型文件也能认出来，导入时不再挑文件名。
- 能看图的模型在 NPU 上收到图片时，会自动换到 CPU 看图。
- 朗读更连贯，自带语音不再一字一顿。
- 老芯片手机的提示说得更明白：该去下载哪个安装包。

### 3.4.1 第 1 包（3040101）

- 「HHHH…」乱码（清除 App 缓存后恢复）：根因判断为 cacheDir 里会影响推理结果的缓存在加载条件变了之后仍被读回——主要是系统提示 KV 落盘（cacheDir/kvprefix/*.kvc，3.2.3 已发现 GPU + 量化 KV 读回会吐「hhh」并关掉该组合），其校验键只有模型文件 / KV 类型 / 闪电注意力 / GPU 与否 / MTP / 专家 / versionCode+原生库，不含上下文长度、批大小、视觉投影（mmproj 开关与 CPU/GPU，Qwen-VL 位置编码不同）、LES、实际 GPU 与系统（驱动）版本；其次是 OpenCL 编译内核缓存（cacheDir/opencl）在系统 / GPU 驱动更新后不失效。修法：① KvPrefixCache.envTag 把上述各项并入校验键；② CacheGuard.stamp：kvprefix / opencl / les 三个目录各放 .stamp（versionCode + Build.FINGERPRINT + 芯片），不一致整目录清空重建（老用户升级后首次启动也会清一次）；③ 生成开头先攒住输出，前 32 个字母 / 数字全相同（或前 8 段以上完全相同）判为乱码 → 取消、清掉这三类缓存、重新加载模型、重试一次并提示，乱码不显示；重试仍坏则照常输出。原生库内的读取失败不在 Kotlin 侧可见，未改 C++。
- 生图下载卡 90%+：FLUX.2 Klein / Z-Image Turbo 的文件顺序是 DiT → Qwen3-4B → libiris_sd.so（raw.githubusercontent.com）→ VAE，前两个约占 93%，卡住的是 GitHub 上的引擎库（国内常连不上，且只有一个地址，最多重试 20 次）。DownloadSources.candidates 对 GitHub 地址追加 ghfast.top / gh-proxy.com 转发（下完仍按 SD_LIB_SHA256 校验才加载）；ImageDownloads.downloadOrder 把 GitHub 文件排到最前。
- 内存保护（engine/load/MemoryGuard.kt）：加载前预检为 SHORT（非 MoE）时 fitContext 按「可用 ×1.25」扣掉超出的 KV，上下文取 512 倍数、最少 2048，只作用于这次加载并提示；生成中每 32 段读一次 MemoryInfo，lowMemory 或 availMem < threshold + 256 MB 时 cancel 并提示（保留已输出）。
- 本地 GGUF 按文件头识别（GgufSniff）：导入时后缀认不出就读前 4 字节，是 GGUF 则补 .gguf；模型目录里 ≥16 MB、无已知后缀的散文件按文件头认出后改名补 .gguf。
- 看图回退（VisionRoute）：GGUF 带 mmproj、当前在 NPU（内置 NPU 运行库无 mtmd）且这轮有图片 → 生成前以 cpuOnly 重新加载（识图走 CPU）并提示；下次正常重新加载回到原设置。
- 朗读卡顿：PcmPlayer 缓冲 0.5 s → 2 s（合成可提前排下一句），每轮先攒 0.3 s 再开播；drain 对未开播的短句先开播；queuedMs 预缓冲中按已写入计。
- 老芯片提示 v250_compat_needed 改白话（7 语言）：说明是芯片较老、去发布页下载文件名带 legacy 的安装包。
- 版本：3.4.1 / 3040101；新增 V3040101Test；V300ReleaseTest / V310Test 首位版本改 3.4.1，V3040001Test 版本检查放宽。

## 3.4.0

- 猜你想贴：刚复制了文字或图片，回到对话页时输入框上方会提示一次，点一下就贴进来。
- 去掉了一些多余的提示，比如复制、保存成功后重复弹出的小字。
- 深色模式下卡片和文字更分明，圆角和间距更统一。
- 输入框：长文字时自动变高、超出后可在框内滚动；停止按钮换了颜色，和发送一眼分开。
- 工具箱按「语音」「效率」分组，常用的排在前面。
- 诊断里可以把日志「以文本分享」，直接发到聊天或笔记 App。
- 模型设置里新增「测最快配置」：自动试几种运行方式，告诉你这台手机上哪种最快，一键应用。

### 3.4.0 第 1 包（3040001）

- 猜你想贴：ClipSuggest / ClipReader / ClipSuggestPill（ui/chat/ClipSuggest.kt）。对话页 RESUMED 且窗口获焦点后读一次；指纹 = ClipDescription.timestamp + MIME，存 SharedPreferences `clip_suggest`，同一内容只读、只提示一次（不是新内容不调 getPrimaryClip，避免 Android 13+ 反复弹「已读取剪贴板」）；EXTRA_IS_SENSITIVE 跳过；文字填入（已有内容时接在后面），图片走 addPicked 作附件；× 关闭。
- 去掉无意义提示：智能体/对话切换 notice、知识库保存成功 ×2、全部添加成功计数（部分跳过仍提示）、角色卡保存、删除这条消息、图标已更换、生图历史「已复用 / 放大完成」；「已复制」类只在 Android 12 及以下提示（CopyFeedback，13+ 系统自带）；生图日志复制提示去掉写死的中文。冗余灰字：模型设置顶部「未单独设置的项跟随全局」、找文件已开语义时的说明、工具子页与标题重复的小标题。
- 主题：柔光暗色卡片 / 次级底色 / 拇指各提一档（1C1D20→1E1F23、26272B→2A2B30），二三级文字提亮，描边 0x1A→0x1F，Legibility 暗色 0.3→0.35；经典暗色二三级文字微调；IrisCard 暗色加细描边；散落的 12/20/28dp 圆角与 14dp 内边距改用令牌。
- 输入框：ComposerInput.maxLines（屏高 30%，键盘弹起 20%，3–10 行，超出框内滚动）；停止按钮反色（ComposerStopStyle）；占位「发消息…」「交给智能体…」；附件预览条沿用。
- 工具页：ToolboxCatalog 分组（语音：朗读 / 语音转文字；效率：悬浮窗 / 找文件），组内按最近使用排序（SharedPreferences `toolbox`）；去掉与侧栏重复的「生图」入口；悬浮窗开启时副标题改「已开启，点开设置」。
- 导出日志：诊断新增「以文本分享」（LogShare：ACTION_SEND text/plain，超过 100 000 字保留首行设备信息 + 最近部分并注明）。
- 测最快配置：模型设置 › 性能（非外部模型）。SpeedTuneMath（候选、综合分 = 读 300 + 写 150 token 折算、最优、跳过判定、应用）+ SpeedTuner（CPU→GPU→NPU 中可用且未崩过的；CPU 且支持即时线程时扫 2/4/6/8/大核数；支持批大小时用最优线程扫 128/256/512，需重载；内存紧张 / 加载失败像内存 / OOM → 跳过；实际后端被回退 → 不可用）；EngineManager.benchOnce（固定约 120 token 提示 + 生成 32）。测完恢复原设置与原加载模型，「应用最快」才写入并重载；可取消。不做自动切档。
- 版本：3.4.0 / 3040001；新增 V3040001Test；V300ReleaseTest / V310Test 首位版本改 3.4.0，V3030601/02/03Test 的版本检查放宽。

## 3.3.6

- 新增「外部模型」：在设置里填上地址和密钥，就能用 DeepSeek、硅基流动、OpenRouter 等在线模型聊天，和本机模型一起在模型切换处选。
- 在线模型的思考过程同样可以折叠查看，回答途中随时可以停止。
- 对话页顶部的模型菜单里新增「即时参数」：温度、回复长度等改完下一条消息就生效，不用重新加载模型。
- 外部模型可以看图了：发消息时附上图片，支持看图的在线模型就能读懂；不支持的会直接告诉你。
- 侧边栏底部按钮按下时只有按钮本身有反馈，连续快点也每次都能打开；下载模型页的大小和格式标签放不下时自动换行，不再挤成一条。

### 3.3.6 第 3 包（3030603）

- 外部模型发图：用户消息带图片时按 OpenAI 多模态格式发 content 数组（`{type:"text"}` + `{type:"image_url",image_url:{url:"data:image/jpeg;base64,…"}}`），多张都发；纯文本消息 content 仍是字符串。
- 图片由 RemoteEngine 自己编码：长边 ≤ 1568、按 EXIF 转正、透明铺白、JPEG 85（单张超 4 MB 再降质量），不受「识图清晰度」限制；读不出的图换成文字「[图片]」。
- 历史图：只带最近一轮用户消息的图片（沿用 withImages），更早的图在文字里是「[图片：名称]」占位。
- RemoteEngine 的 ModelDetails.supportsVision = true；去掉 3030601 的「外部模型只发文字」提示；附件菜单本就未按模型隐藏图片。
- 带图请求被拒（400/415/422 或流中 error，信息含 image / vision / multimodal / 图片 等）→ 短提示「这个模型不支持看图」（7 语言）。
- 版本：3.3.6 / 3030603；新增 V3030603Test；V3030602Test 版本号放宽为 30306xx。

### 3.3.6 第 2 包（3030602）

- 侧栏底部工具按钮：按压缩放 + 水波纹只画在胶囊上（共享 MutableInteractionSource，pressScale + indication），整列仍是热区。
- 「点多了有时点不了」根因：ModalNavigationDrawer 的 anchoredDraggable 在抽屉开/合动画未停稳时按下即开始拖动（startDragImmediately），子项 clickable 的点按被取消；另外从侧栏跳页时 drawer.close() 跑在对话页的 scope，页面离场后协程被取消，抽屉可能以「仍打开」状态被保存。改为 Initial 阶段自行判定点按（不消费、touch slop 内抬起即触发，不防抖），回到对话页时把未关好的抽屉直接放到关闭位。
- 下载模型页：推荐卡底部的大小 / 格式切换组 / MTP / 内存适配标签改为 FlowRow 换行，标签 softWrap=false 不再被压窄；在线搜索卡标签行、导入按钮行、失败重试按钮行同样改为可换行。
- 模型菜单「即时参数」：温度、Top-P、Top-K、Min-P、重复惩罚、最大回复长度；与设置 › 生成同一份数据；外部模型只显示温度 / Top-P，LiteRT / Edge0 隐藏 Min-P 与重复惩罚；可恢复默认；当前模型有单独设置时给出提示。
- 版本：3.3.6 / 3030602；新增 V3030602Test。

### 3.3.6 开发记录（3030601）

- 新格式 ModelFormat.REMOTE + RemoteEngine（InferenceEngine 实现）：POST {base}/chat/completions，stream=true，SSE 解析 delta.content；delta.reasoning_content / reasoning 包成 `<think>…</think>` 走现有思考折叠；停止 = 断开连接（Done CANCELLED）；服务端回整段 JSON 也能读。
- 请求体：历史去掉 `<think>`、连续同角色合并（DeepSeek 推理模型要求）；带 temperature / top_p / presence / frequency / seed；不发 max_tokens（推理模型思考长，交给服务端默认）。
- 错误归类（RemoteErrors）：401/403 密钥、402 余额、404 地址或模型、429 频率/额度、5xx 服务、网络/超时，7 语言短提示；提示里密钥打码。
- 供应商存储 RemoteProviders（SharedPreferences）；密钥 RemoteKeys：Android Keystore AES-GCM（与 MCP 令牌同方式），应用本就 allowBackup=false；不写日志。
- 设置 › 外部模型（RemoteModelsPage）：预设 DeepSeek / 硅基流动 / OpenRouter / 自定义，名称、Base URL、API Key、模型（手填或 GET /models「获取列表」多选）。
- 模型切换处 = 本地模型 + 外部模型（标「API」）；外部模型不进模型管理列表，ModelRepository.find 兜底查外部模型（上次使用 / 默认模型照常）。
- 加载：不做内存预检、不预热；只有一个可用后端（CPU 位占位，显示「API · 名称」）；历史预算按 64K；档位变化不重载；选外部模型时附件图片不发送并提示。
- 本机 API 服务端（server/）未改。
- 版本：3.3.6 / 3030601；新增 V3030601Test。

## 3.3.5

- 对话里的代码块不再撑出屏幕，长代码在块内左右滑动；消息下面的按钮在小屏上也不再超出。
- 思考内容展开、收起更顺更快；输入框的「+」点开后变成「−」。
- 聊天列表上下边缘轻轻淡出；侧边栏底部的按钮换成胶囊样式。
- 消息菜单新增「选择文本」：选大段文字时拖到屏幕边缘会自动滚动；长按表情符号也能选中了。
- 「删除全部对话」移到「存储空间」页最底部。
- 点一下语音按钮，直接进入全屏语音通话。

### 3.3.5 开发记录（3030501）

- 侧栏底部工具按钮：圆形 → 长方圆胶囊（高 36 dp、宽 ≤ 60 dp，DrawerNavText.PILL_*）。
- 代码块 / 表格：boundedWidth（父级有限宽照用，不限宽时按屏宽封顶）+ clipToBounds，长行只在块内横滑（CodeWidth）。
- 消息操作行：Row → FlowRow，按钮 40 → 36 dp（ActionIcons.BUTTON_DP），用时/速度放不下时换行。
- 思考块：ScrollSafeFold 新增 tweenMs（220 ms，FoldMotion.THINK_MS），高内容也有伸缩动画（heightCapped）；去掉 Row + IntrinsicSize.Min（每帧二次测量长文本），竖线改 drawBehind。
- 「删除全部对话」从设置首页移到存储空间页最底部（走 StoragePending.AllHistory，聊天记录分组里不再重复）。
- 附件「+」→「−」：AttachToggleButton（转动 + 交叉淡化，API 31+ graphicsLayer 轻模糊，AttachToggleMotion）。
- 聊天列表 chatEdgeFade：离屏合成 + DstIn 渐变遮罩，渐隐区止于列表上下留白；外侧 45% 轻模糊（3 dp，API 31+），生成中不模糊；参数在绘制阶段读取，不重组（EdgeFade）。
- 选择文本：长按 emoji 时 Compose 1.7.6 的 WordIterator 不把 emoji 当单词 → 空选区；IrisTextToolbar 遇到空选区自动全选本条（EmptyPick）。列表内 SelectionContainer 无法拖到边缘自动滚动（选择柄在独立 Popup 窗口、坐标按消息自身累加），新增「选择文本」全屏页（SelectTextPage / TextPick）：自绘选区与选择柄，长按选词（emoji 整个选中），拖到上下边缘每帧自动滚动并按手指位置续选。
- 语音胶囊单击直接全屏（VoiceTapStyle.TAP_OPENS_BAR = false，voiceThrow 抛出动画恢复）；对话条代码与 VoiceSecondTapCatcher 保留但不再激活。
- 版本：3.3.5 / 3030501；新增 V3030501Test。

## 3.3.4

- 修复：灵动岛展开时出现直角黑块、收起时漏字。
- 修复：发送没成功时，输入的文字和附件被清空；选好附件后去别的页面再回来，附件不见了。
- 修复：离线翻译途中切到后台可能闪退；两个生图模型同时下载可能把共用文件下坏。
- 修复：取消加载有时不生效、下载进度显示到别的卡片上，以及一批其他稳定性问题。

### 3.3.4 开发记录（3030401）

- 全量审查 46 条修复：引擎（取消加载排队/预热、reload 原子、Edge0 取消与卸载、HTP 临时失败不缓存、图片占位符被裁时关 vision）、对话（发送被拒不清空、待发附件进 VM、长气泡/代码块不 clip、跨会话排队、图片编辑历史上限、purgeHook 泄漏、open 竞态）、下载（同目标文件加锁、推荐卡认领、暂停时阻止新下载、导入长度核对、语音/翻译包 Job 进单例）、数据（设置/记忆/配置解码失败先备份、回收站不丢对话、索引与磁盘核对）、服务（API 鉴权前不读请求体、连接上限、前台服务启动失败不崩、唤醒锁续期、MCP/图片拉取上限）。
- 版本：3.3.4 / 3030401。

## 3.3.3

- 下载推荐重新整理：每个模型一张卡，可以切换 Q4_0、Q4_K_M、MNN 或官方版；新增能看图推理的 Qwen3-VL。
- MoE 模型默认打开「专家按需加载」，激活专家数默认 8，更省内存。
- 特色模型栏先收起。

### 3.3.3 开发记录（3030301）

- 推荐列表按 RJ 12-06 清单重排：Gemma 4 E2B/E4B/12B（GGUF + LiteRT）、Qwen3.5 0.8/2/4/9B、Qwen3 0.6/1.7B、Qwen3-VL 2/4/8B Thinking（GGUF + MNN）、Spark X2.6 1.7/4B、Nanbeige 4.2 3B、MiniCPM5（Q4_0 / APEX / LCO）、Edge0-35B。去掉 Opus 蒸馏、Qwen3 4B/8B、MiniCPM5 Q4_K_M。
- GGUF 源：unsloth（Qwen / Gemma / Qwen3-VL，mmproj-BF16）、bartowski（Spark、MiniCPM5 Q4_0、Nanbeige），HF 与魔搭同名仓库同大小同 sha256（2026-12-06）。
- Item.variant + FormatPairs 排序/默认 Q4_0；同仓库两量化用 RecommendedCatalog.lastStarted/ownsHub 区分下载状态。特色模型栏不显示（SHOWN）。
- MoE：EffectiveModelConfig.moeCpu 默认 true；MoeLoad.expertUsed 设置 0 时用 min(8, 模型值)。
- 版本：3.3.3 / 3030301。

## 3.3.2

- 下载模型页新增「收藏」：打开模型点星标就能收藏，下载过的模型也会记下来，以后一点就能再找到。
- 开了「全部文件访问」时，导入手机里已有的模型可以直接使用原文件，不用再复制一份；移除时只从列表去掉，不删文件。
- 修复：生图时加了参考图，有时一点生成应用就闪退。
- 内存不够被系统连续关掉时，不再每次打开都弹错误，也不会一打开又自动加载模型。
- 下载、生成、生图时的后台通知更稳，很快结束的任务不会再让应用闪退。

### 3.3.2 开发记录（3030201）

- 生图闪退（问卷反馈，FLUX.2 Klein + 参考图）：ImageGenJobService 在 onCreate 里订阅任务进度，任务秒失败时会在 startForeground 之前 stopSelf，系统抛 ForegroundServiceDidNotStartInTimeException。订阅移到 startForeground 之后；GenerationService 同样处理；DownloadService 在 startForeground 前收到 stop 时先记下、进前台后再停，空任务也先进前台再停。
- 连续被杀：CrashGate.killStreak 统计最近连续「前台 / 可见时被系统结束」的次数（getHistoricalProcessExitReasons 最近 4 条），≥2 时报告只记日志不弹窗（foldRepeat），启动预加载跳过并提示（PreloadDecision.SKIP_REPEATED_KILLS）。
- 收藏 / 下载过：ModelBookmarks（纯函数）+ ModelBookmarkStore（SharedPreferences iris_model_bookmarks），下载模型页第 5 个标签；推荐详情和在线仓库面板标题右侧星标；下载完成（MNN 仓库、推荐 GGUF、在线 GGUF）记入下载过，最多 30 条。
- 直接使用原文件：ModelLinks（文档 id → 路径、能否直接用）；开全部文件访问、单个 GGUF、不在模型文件夹时弹「直接使用 / 复制一份」；路径存 iris_model_links，refresh 时列出（LocalModel.linked），删除只移出列表。
- 版本：3.3.2 / 3030201。

## 3.3.1

- 对话页的进度胶囊缩成一个小圆点，不再挡住消息，点一下展开；出现和收起改成从角落长出来、缩回去。
- 在线找模型时默认只显示能直接下载的对话模型，需要申请、语音和生图的先藏起来，点「显示全部」就能看到。
- 改完参数重新加载更稳：关掉设置面板不会再打断加载，卸下旧模型后会等内存腾出来再加载。
- MiniCPM5 推荐换成更小更快的 APEX 版，替掉原来的 Q3 版。
- 内存放不下整个模型的 MoE 模型不再走 NPU，避免回复变成乱码。
- 修好几处少见的小毛病：从很老的版本升级时文件搬家更稳，本地服务出错时不再反复空转。
- 设置里几处说明小字和下面的卡片挤在一起，现在留出了间距；NPU 那句说明改得更好懂。

### 3.3.1 开发记录（vc343–vc345、3030104）

- 灵动岛：DynamicIsland 新增 compact（MainActivity 在对话页传 true），收起态 PILL 改为 34 dp 圆点（DotRing：图标外圈进度 / 不定进度转圈 / 完成失败符号），点开仍展开成卡片；生图完成大图不受影响（IslandLogic.dot）。进出场由 slideInVertically 改为以左下角为原点的 scaleIn / scaleOut（IslandLogic.GROW_FROM = 0.35）+ 淡入淡出，同一条弹簧。
- 下载模型在线列表：GgufSearch.HitKind（TEXT / VOICE / IMAGE），HF 按 tags + pipeline_tag + GGUF 架构 + 名字判断，魔搭按 Tasks + 名字；拿不准算对话。默认只列 `!gated && kind == TEXT`（GgufSearch.listed），提示行显示隐藏数量，「显示全部」开关（rememberSaveable）。
- 重新加载：ModelConfigSheet 的「重新加载以应用」改用 AppContainer.scope（以前用面板的 rememberCoroutineScope，关面板会取消正在进行的加载，导致加载失败）；设置页与对话页上下文长度的重载同样改用 AppContainer.scope。EngineManager.reload() 在 unload 与 load 之间等内存回收（ReloadSettle：每 250 ms 读 availMem，两次涨幅 < 64 MB 或满 3 秒即继续）。只改 Kotlin，原生库不变。
- vc344：GgufQuant.chainFor 新增 moeCpu 参数，MoE 且专家按需加载（moe_cpu）时链里去掉 NPU（专家留 CPU、其余在 HTP 会每层交替，MiniCPM5 乱码），EngineManager 传入并记日志 `moe_cpu: NPU skipped`；整模型常驻的 MoE 仍可用 NPU。推荐里 MiniCPM5 Q3_K_M（bartowski）换成 APEX-I-Compact（mudler/MiniCPM5-15B-A2.5B-APEX-GGUF，7,375,484,160 B，sha256 ce9b7b52…，魔搭同名仓库同文件）。
- vc345：IrisApp 启动时 migrateIfNeeded → clearStaleTreeGrant → migrateLegacyFolder → migrateLayout 合并进同一个 IO 协程按顺序执行（之前两个协程并行，老版本升级时可能一边往 Download/IRIDIS 复制一边整理）；jni_bridge nativeGpuLastLog 改用 utf8_to_jstring（NewStringUTF 遇非法 UTF-8 会让 JNI 中止）；HttpServer accept 失败改为 100 ms 起翻倍、最多 5 s 的退避，日志只在第 1 次和每 20 次记一条（acceptBackoffMs）。V345HardenTest。
- 3030104（编号改为 主×1000000+次×10000+修订×100+包序）：说明小字（GroupFootnote）后面紧跟无标题卡片时补 16 dp 间距（模型与加载页 NPU 段、知识库页回收站前）；角色编辑页两张卡片之间补间距；生图自检展开后卡片与折叠行之间补间距。NPU 说明文案改白话（settings_9a3ae4）。V3030104Test 防回归。

## 3.3.0

- 支持 MiniCPM5-15B-A2.5B（面壁的 MoE 模型，会思考）：推荐里有 Q4、Q3 两个版本，官方 LCO 版也能下载（标为实验），LCO 版可以调「激活专家数」。
- 内存不够的手机上，大的 MoE 模型会自动改用「按需读取」的方式加载，减少被系统关掉的情况；性能浮窗里的内存改为显示实际占用。
- 推理引擎和 NPU 运行库更新；智能体能读懂 MiniCPM5 自带的工具调用格式，回复里不再露出调用文字。
- 设置首页新增「诊断」：导出日志、崩溃日志、NPU 日志和生图日志都集中在这里；闪退后的提示里也能直接导出日志。
- 语音按钮单击进入对话条式语音聊天，快速点两下进入全屏；下载带视觉的模型时默认一起下载视觉投影，已下载的模型也能补下。
- 改温度等采样参数不再提示重新加载；导入旧版 Genie 模型包时会说明原因；设置页顶部不再有白色遮罩；关于页顶部卡片更矮一些。
- 打开应用时，开屏图标会有一段不到 1 秒的小动画。

3.3.0（vc342）合并了 3.2.5 开发期间（vc332–vc341，未公开发布）的全部改动，技术细节见下方「3.3.0 开发记录」。

### 3.3.0 开发记录（vc332–vc341）

- 支持 MiniCPM5-15B-A2.5B（vc332）：内置 llama.cpp 从 v1.1.0（1715275）升到 b12939（0df4073，2026-12-02），含 b12847 起的 minicpm5_moe 架构。native-patches 随之 rebase：llama-mmap-prefetch.patch 不变；llama-les.patch 与上游新增的 get_yarn_attn_factor、FP8/NVFP4 权重 scale 检查合并（检查跳过 LES 合成的槽位视图），A2 拆分条件改用 get_weight_scale()。LES 仍只用于 qwen35moe，MiniCPM5 按普通 MoE 加载（可开专家按需加载）。兼容版原生库（libiris_llama_compat.so）未重编，不能加载 MiniCPM5。
- Hexagon NPU 版 GGUF 引擎（libiris_lhtp.so + libiris-hexagon.so + libiris-htp-v73…v85.so）改为与主引擎同一提交：官方 b12939 snapdragon 包，整套替换（此前运行库停在 b12099）。b12939 起 ggml-hexagon 用前缀「libggml-htp-v」拼 skel 名，build-llama-htp.sh 同步改名并在打包时核对 libiris_lhtp.so 导出了运行库需要的全部 ggml 符号。
- 推荐「对话」新增两项：MiniCPM5 15B-A2.5B Q4_K_M（官方 openbmb/MiniCPM5-15B-A2.5B-GGUF，9.12 GB，魔搭 OpenBMB 同名仓库可下）与 Q3_K_M（bartowski/MiniCPM5-15B-A2.5B-GGUF，7.51 GB），Apache-2.0。GGUF 自带模板是 ChatML + <think>，思考开关沿用现有 enable_thinking 处理（开：预填 <think>；关：空思考块）。
- 智能体：读懂 MiniCPM5 自带的工具调用 `<function name="…"><param name="…">…</param></function>`（含 CDATA 多行值），流式时在 </function> 处停下并隐藏调用文本。
- 修复（vc333）：MiniCPM5-15B-A2.5B Q4_K_M（9.1 GB）在 16 GB 手机（Redmi K90 / 8 Elite）上 CPU 约 1 tok/s、GPU 约 0.7 tok/s，CPU 占用约 8%、常驻内存约 3 GB。原因是内存预检把它判成「偏紧」，自动打开了专家按需加载：KV 按文件大小估成 228 KB/token（8k 上下文 1.9 GB；实际 2 个 KV 头 × 28 层只有 28 KB/token、0.23 GB），GPU 还要再加一份权重；按需加载时整文件 MADV_RANDOM、不预读，每个 token 约 0.8 GB 专家按 4 KB 页从闪存读。现在 GgufQuant 从 GGUF 头读 block_count / head_count_kv / key_length / value_length 算 KV（MoE 模型用于预检）；自动判定改为「整模型常驻所需（权重一份 + 1/16 余量 + KV + 300 MB）≤ 此刻空闲 × 1.25，或 ≤ 总内存 70%」才算放得下，放得下就整模型常驻（CPU 预读 + repack，GPU 全部 offload），这个模型加载崩过则仍按需加载。12 GB 手机上的 MiniCPM5 Q4 仍按需加载（Q3 视机型总内存，处在边界上）。只改 Kotlin，原生库不变。
- 修复（vc334）：16 GB 手机（Redmi K90，HyperOS）CPU 常驻跑 MiniCPM5 Q4_K_M 约 10 tok/s，但手机只剩约 1.5 GB，生成到一半被系统杀掉（低内存）；同时性能浮窗内存只显示约 237 MB。CPU 常驻时 Q4_K/Q6_K 权重全部 repack 进匿名内存（关 mmap 也一样约 10 GB），系统只能换出（内存扩展 / zram）或杀进程。整模型常驻判定改为只看「常驻所需 ≤ 总内存 60%」（原 70%，并去掉「此刻空闲 × 1.25」放行）：16 GB 手机（MemTotal ≈ 15 GiB）上 Q4（≈ 9.5 GiB）改走专家按需加载（慢，不再被杀），Q3_K_M（≈ 7.9 GiB）仍常驻；推荐文案改为 Q4 需 24 GB、Q3 需 16 GB。引擎在主进程内（无独立推理进程），浮窗内存改为 VmRSS + VmSwap（被换出的权重也算），分项 RssAnon / RssFile / VmSwap 每 10 秒写 logcat（IrisResource「perf mem」）。只改 Kotlin，原生库不变。
- 专家按需加载「中间模式」（vc335，需重编原生库）：MoE 模型放不下整模型、在 CPU 上按需加载时，以前整文件 MADV_RANDOM、关掉 CPU 额外 buffer（use_extra_bufts=false），注意力 / 共享专家 / 输出层也失去 Q4_K/Q6_K repack，专家按 4 KB 缺页同步读。现在 CPU-only 且 mmap 时：专家张量（ffn_*_exps）经 tensor_buft_overrides 留在普通 CPU buffer（文件映射，可回收页缓存，不 repack），其余张量照常 repack 常驻（use_extra_bufts 保持开）；文件不再整体 RANDOM（fadvise SEQUENTIAL 的正常预读，无 MAP_POPULATE / WILLNEED），ggml-cpu 的 MUL_MAT_ID 在分组后对本次选中的专家区段发 madvise(WILLNEED)，并行预读而非逐页缺页。llama-mmap-prefetch.patch 新增 llama_set_mmap_experts() 与 ggml_cpu_set_moe_willneed()（默认关，只在中间模式开）。GPU 时的专家按需加载、LES（qwen35moe）与关 mmap 时不变。同时：整模型常驻的 MoE 走 CPU 时写标记（加载到卸载全程，生成中另记），进程若因内存不足被杀（ApplicationExitInfo REASON_LOW_MEMORY，或 SIGKILL / OTHER 且描述含 lmk/memory 等，前台或可感知、或正在生成），下次自动判为放不下、走中间模式；模型设置里手动关「专家按需加载」仍强制整模型常驻。
- 专家预读（vc336，需重编原生库）：中间模式（CPU-only + mmap，专家留在文件映射）下，每个 MoE 层在第一个专家矩阵乘之前，把本层选中专家的 gate / up / down 三个张量区段一起排队预读（以前 up / down 要等到各自的 MUL_MAT_ID 才发 WILLNEED）；同时用下一层的路由器（ffn_gate_inp，加 exp_probs_b，sigmoid / softmax 按模型的打分方式；输入为本层 FFN 输入按两层 ffn_norm 权重比换算）预测下一层的 top-k 专家并提前排队，读盘与本层 FFN、下一层注意力的计算重叠。预读由后台线程（iris-moe-pf）发 madvise(WILLNEED)，计算线程只入队、不等 IO；新的一层开始时丢弃已过时的预测请求，新一轮图开始时清空队列。新增的图节点只读不写、输出无人使用，模型结果不变（主机 aarch64 随机小 minicpm5_moe 模型 2 / 4 线程开关对比，24 步 logits 逐字节一致）。生成结束写 logcat（IrisResource「moe prefetch: predicted x/y experts」）报告预测命中率与排队字节数。llama-mmap-prefetch.patch 新增 llama_set_moe_prefetch() / llama_moe_prefetch_stats()（默认关，只在中间模式开）；GPU、LES、整模型常驻不变。
- 修复（vc337，需重编原生库）：MiniCPM5 智能体调用工具时，回复里露出 `name="web_search">{"query": …}`。MiniCPM5 的 `<function`、`</function>`、`<param`、`</param>`（以及 `<tool_call>` 等）在词表里是特殊（控制）token，原生解码按 special=false 把它们吞掉，解析器认不出调用开头、也藏不住。原生加载时只把文字正好是这些工具调用标签的控制 token 标出来解码时照常输出（结束 token 不算），其他特殊 token 仍隐藏；解析器另外支持 `<function name="x">{JSON}</function>` 形式，并兼容旧原生库吞掉标签后的 `name="x">{…}` / `name="x"> name="k">v`（只认已注册工具名），流式时不闪出调用文本、JSON 闭合即停。
- 修复（vc338，需重编原生库）：NPU（Hexagon，实测 v79 / 小米 K90 16 GB）跑 MiniCPM5 等 MoE 模型且专家按需加载（专家在 CPU、其余在 HTP，HTP / CPU 分段每层交替）时输出乱码。上游调度器 bug（llama.cpp issue #32994）：ggml_backend_sched_prefetch_inputs 提前把下一段输入拷进主机副本，而该副本由 ggml-alloc 按下一段起点分配，可能与当前 HTP 分段还在读的 host buffer 张量重叠，被提前覆盖。移植上游修复 PR #33496 为 native-patches/ggml-sched-host-overlap.patch（只改 ggml-backend.cpp：重叠时不提前拷），libiris_lhtp.so 与 libiris_llama.so 重编；HTP skel 与 libiris-hexagon.so 不变。整模型常驻 NPU（无交替分段）本来就正常。补丁另导出标记 ggml_iris_sched_overlap_fix，CI 编完核对 libiris_lhtp.so 含此修复。NPU 运行库同时带上 vc335–vc337 的原生改动（含 MiniCPM5 工具调用标签不再被吞）。
- vc339：设置首页新增「诊断」，导出日志（txt）、完整日志包（zip）、上次崩溃日志、NPU 日志、复制生图日志和资源诊断都在这一页；存储空间里只留备份与恢复。闪退后的提示框里加了「导出日志」。语音按钮单击直接进入对话条式语音聊天，快速点两下切到全屏（设置里不再有样式开关，快捷方式和小组件仍进全屏）。下载带视觉的模型时默认勾上视觉投影（同一仓库有多个时优先 Q8）；已下载但没有投影的 GGUF 模型，在模型设置里可以「下载视觉投影」。模型设置只在改了上下文、后端、线程、投影这类需要重新加载的选项时才显示「重新加载以应用」，温度等采样参数改了马上生效。导入缺少 metadata.json 的旧版 Genie 模型包时直接说明原因（附打包用的 QAIRT 版本）。关于页顶部卡片变矮一些。
- vc340（需重编原生库）：推荐「对话」里的 MiniCPM5 两项（Q4_K_M openbmb、Q3_K_M bartowski）换成一项官方 Q3_gud LCO（openbmb/MiniCPM5-15B-A2.5B-Q3_gud-LCO-GGUF，MiniCPM5-15B-A2_5B-Q3_gud-LCO.gguf，6,819,610,624 字节，Apache-2.0，魔搭 OpenBMB 同名仓库同一文件）。下载完按固定 SHA-256（eaf2ebe8…0e17）校验，不符不入模型列表；以前下载的 MiniCPM5 文件照常可用。LCO 文件的专家按 expert-major 重排进 blk.N.moe_exps_packed.weight 并带训练好的专家预测器，标准 llama.cpp 读不了：新补丁 native-patches/llama-les-lco.patch 移植自 tc-mb/llama.cpp-omni c4ae744（MIT），在 CPU 上把专家从文件按需读进槽位（LES），只预读常驻部分，预测器只用于提前读、不改变路由；LES 关时整文件映射（对照用）。App 按 GGUF 头里的 les.moe.layout 认出 LCO（不看文件名），这类文件只走 CPU / llama.cpp（不先试 NPU / GPU），不开 MTP，不用系统提示 KV 落盘，用模型自己的激活专家数；内存预检按常驻权重 + 槽位 + KV + 开销估算；LES 请求了却没启用时把原因显示给用户，启用时后端显示「CPU · llama.cpp · LES」。模型设置里 LCO 只保留 LES 开关（默认开）。宿主机测试（scripts/les-lco-host-test.sh）：小 LCO 模型各种槽位 / 预测器 / 窗口组合与整文件映射逐字节一致、损坏文件都报错不崩、qwen35moe 原地 LES 不受影响；官方 6.8 GB LCO 文件开关 LES 与预测器输出一致。安卓上的速度与内存占用还要在手机上实测。fetch-deps.sh 改为按整套补丁栈判断已打到第几个，重复运行不再出错。
- vc341（需重编原生库）：用户在 Redmi K90 上实测普通 MiniCPM5 Q4（中间模式 + 预读）约 11 tok/s，官方 LCO Q3 只有约 4 tok/s。推荐「对话」恢复 vc339 的两项普通版（Q4_K_M openbmb、Q3_K_M bartowski），官方 LCO 改名「MiniCPM5 LCO 15B-A2.5B（实验）」排在普通版后面，说明写「实验」。LCO 加载方式改为与普通 MoE 同一常驻判定（常驻所需 ≤ 总内存 60%，加载崩过或被低内存杀过则不算）：放得下时整文件映射（不建槽位、不 preadv 拷贝），对专家区按「一个专家自己的字节数」发 WILLNEED，并开中间模式的专家预读（本层选中 + 用下一层路由器预测），与普通 GGUF 中间模式同一路径；放不下才走 vc340 的槽位流式（LES），训练预测器仍只用于提前读。模型设置里 LCO 的 LES 开关默认改为自动（放不下时才开），并显示「激活专家数」（1 到模型自带值）：文件布局仍按文件自带 top-k 校验，运行时用 llama_set_n_expert_used 在上下文上调小，流式时前瞻 K 跟随实际 top-k。新补丁 native-patches/llama-lco-inplace.patch（packed 专家视图的 WILLNEED / 预读范围只读本专家，普通 GGUF 不变）；iris_engine 导出 iris_lco_inplace_support，native.yml 核对。宿主机测试新增：小 LCO 原地 + WILLNEED、top-k 2（运行时）与普通 GGUF top-k 2（加载覆盖）、槽位 + 预测器 top-k 2 逐字节一致；真实 6.8 GB LCO 文件：槽位 160 + 预测器与原地映射输出一致；激活专家数 8 时原地 + WILLNEED 与槽位 160 输出一致。
- 开屏动画（vc341）：系统 SplashScreen 加 windowSplashScreenAnimatedIcon（drawable/iridis_splash_anim.xml，AnimatedVectorDrawable：标志从 0.55 倍、转 -90° 淡入，回弹到原大小）与 windowSplashScreenAnimationDuration 700 ms，日夜主题都加；不加开关，不推迟进入主页。
- 简约顶栏：设置子页顶部去掉 vc330 加的实心底与渐隐遮罩，只留返回键与标题胶囊浮在内容上。

## 3.2.4

- 省电（vc331）：GGUF 在 CPU 上推理时，llama 上下文以前不挂 ggml 线程池（GGML_OPENMP 关），ggml-cpu 每次图计算（每出一个 token）都新建再 join 一组工作线程。现在纯 CPU 加载时 iris_engine 在解码线程上用 ggml_threadpool_new 建一个常驻线程池，llama_attach_threadpool 同时用于解码与预填充（MTP 草稿上下文共用）。线程仍从解码线程创建，继承资源档的核心与 nice；线程数变多（降温回升）或核心 / nice 变了（换档、实时切档）时改用匹配的池或新建（每次加载最多 4 个，之后退回每图新建）。轮询保持 ggml 默认，token 之间暂停线程池（ggml_threadpool_pause），工作线程在两次解码之间睡眠，和以前线程不存在时一样不空转。GPU / NPU 加载不变。卸载时先释放上下文再释放线程池。兼容版原生库（libiris_llama_compat.so）未重编，保持原样。

## 3.2.3

- 修复：GPU（OpenCL）+ 量化 KV（Q8_0/Q4_0）时，系统提示 KV 落盘读回后模型一直输出同一个字（如 hhh）。原因：ggml-opencl 的 set_tensor 把整块量化 KV 当权重转成 SoA 布局并按整块大小读数据。现在这种组合不落盘（KvPrefixCache.supported）；缓存标签另加入原生库版本与激活专家数，App 升级后旧缓存自动作废。
- 修复：主页布局编辑页左右两组按钮放满时贴在一起（LayoutPage.EditRow 改为与主页 LayoutRow 相同：左组 weight、两组间固定 8dp）。
- 检查更新（vc330）：关于页新增「检查更新」（GitHub releases/latest，8 秒超时，tag 去掉 v、版本名去掉 -full/-compat 后按数字比较）与「自动检查更新」开关（默认开，启动时每 24 小时最多一次，后台、失败不提示）；发现新版本弹窗：去下载 / 忽略此版本 / 稍后。逻辑在 data/UpdateCheck.kt（V330Test）。隐私说明补上「检查更新时联网」（7 种语言）。
- 侧边栏（vc330）：去掉「模型」按钮（顶部模型菜单的「管理」仍可进入模型页）；剩下 5 个入口改成等宽圆形浅底图标 + 小字，新对话与历史列表之间加细分隔线，选中的对话圆角更大。新手引导侧栏说明同步去掉「模型」（7 种语言）。
- 修复（vc330）：简约风格下设置子页（关于页最明显）往下滑时，文字从状态栏、返回键和标题胶囊周围露出来。共用顶栏 IrisTopBar 在简约下改为页面底色的实心顶栏（底边短渐隐），撤销 3.0.1 r4 的「简约不画遮罩」。
- 许可清理（vc330）：彻底移除三个非商用语音包 Piper 小雅（vits-piper-zh_CN-xiao_ya-medium）、Matcha 标贝（matcha-icefall-zh-baker）、ZipVoice（zipvoice-distill-int8-zh-en）：枚举、清单、加载代码、「快 / 像」步数设置、关于页致谢与 THIRD_PARTY_NOTICES 条目一并删除；VoiceKind.CLONE、VoicePack.delisted 删除。旧版装过的文件夹启动时静默删除（VoiceModelStore.purgeRemoved）。克隆音色只由 ZONOS3 模仿：旧的 cloneVoiceId 启动时迁到 zonosClone（装了 ZONOS3 且音色还在）或清空，朗读回到所选模型；角色卡绑定的克隆音色在装了 ZONOS3 时由 ZONOS3 模仿，否则忽略。设置里存的旧包 id 按 id 查找不到时回退到第一个已装模型，不崩溃。

## 3.2.2

- 修复：ZipVoice（已下架）删除后「克隆音色」整栏消失。现在装了 ZONOS3 就显示该栏：克隆音色可录、可选（VoiceChoice.pickCloneVoice → ZONOS3 zonosClone）、可试听（SpeechSynthesizer.prepare 对 override 走 ZONOS3）；ZipVoice 行只在已安装时出现。

## 3.2.1

- ZONOS3 音色：设置 › 语音 › 音色 打开面板，可选 27 个预设音色（中文两个在前），或「我的克隆音色」——ZONOS3 直接拿录好的参考音频模仿（另存 ref.wav 传给原生 speaker_wav，不需要 ZipVoice）。原生库不用重编。

## 3.2.0

- 朗读新增 ZONOS3 语音（设置 › 语音 › 朗读模型）：ZONOS3-Mini（Apache-2.0），Q8_0 主模型约 855 MB + 音频头约 476 MB。声音更自然，中英混读，女声 / 男声对应模型自带的两个中文音色，语速滑块可用，边生成边播放。走内置 llama.cpp v1.1.0（zonos3 + mtmd），只用 CPU；不支持 i8mm 的旧 CPU（兼容版原生库）不能用。
- 聊天页：去掉手势条（小白条）后面的实心底色，回复不再在输入框下方被切成半截，内容一直滑到屏幕底部。
- 主页栅格统一（4/8/12/16/24）：输入框与顶栏同为 16dp 边距，输入框内上排、文字、下排左对齐（内边距 12dp）；按钮两档高度 40dp（顶栏、语音/发送 72×40）/ 32dp（智能体、技能、思考、速度、加号），胶囊按文字自适应宽度（不额外加宽）、间距 8dp。
- 修复：应用图标默认 / 夜色两款随系统深浅色一起变（drawable-night 覆盖了 ic_launcher_background/foreground）；删掉 night 覆盖，夜色图标用独立前景 ic_launcher_foreground_night。
- 语音聊天新增「对话条」样式（设置 › 语音 › 语音聊天样式：全屏 / 对话条）：聊天记录留在屏幕上，底部语音条（小光球、状态、静音 / 打断 / 挂断）代替输入框。
- 彩蛋：节日当天空对话页换成节日问候（公历节日 + 2026–2030 春节 / 除夕 / 元宵 / 端午 / 中秋，中英文）；闲言碎语加量、清晨问候、节日句；空对话页连点标志 7 下转一圈并冒一句碎碎念。
- 主页布局设置页预览按同一栅格对齐（行高 40、按钮 32、间距 8、内边距 12），速度不再画箭头。
- 速度按钮改成和思考一样：点一下换下一档，长按弹出档位条滑动选择；去掉下拉箭头和弹出卡片，按档位由白到蓝着色。智能体输入提示改为「可调用工具」。
- 原生：libiris_llama 新增 iris_tts.cpp / jni_tts.cpp（JNI 类 voice.ZonosNative），需重编原生库。

## 3.1.6

- 关于 IRIDIS 新增「作者与社区」：作者、GitHub 源码、QQ 群（点按弹出二维码，可复制群号）、参与开发（贡献指南）、官方下载渠道说明（只在 GitHub Releases 与 QQ 群免费发布，别处付费请退款）。
- 新手引导：侧栏快捷入口说明加入工具箱（悬浮窗、语音、找文件）；设置页新增「主页布局」一步（在「新手引导」之前）。
- 仓库：README 去掉「某版新在哪」，加「官方渠道」；NOTICE 加商标说明（名称与标志不在 Apache-2.0 授权内）；内部开发文档移到 docs/dev/；CI 改用 NDK r30（与预编译 MNN 一致），lint 0 error，全部单测可编译并通过。

## 3.1.5

- 本地 API 新增语音接口：语音识别 `/v1/audio/transcriptions`（上传音频返回文字），朗读 `/v1/audio/speech` 支持 `model` / `voice` 参数；`/v1/models` 同时列出已安装的语音模型。
- 依赖：内置 llama.cpp b12099 → v1.1.0（ggml 1.1.1；旧 llama_batch API 已弃用但仍可编译），native-patches 随之更新。Hexagon NPU 版 GGUF 引擎（libiris_lhtp / HTP skel）仍停在 b12099。

## 3.1.4

- 依赖：GenieX（geniex-android）0.10.0 → 0.12.0（QAIRT 2.50 → 2.51；HTP 上 MTP 解码对齐 llama.cpp、MTP heads 加载与 drafter KV 同步修复、≥2 GiB 模型跨 HTP session 分层）。运行库按 0.12.0 AAR 重新固定大小与 SHA-256（52 个库、加载顺序不变），需重新下载一次。
- GenieX 采样：0.12 起显式传入的采样值（含 0）按原样使用。IRIDIS 现在逐项传用户设置，语义与自带 llama.cpp 引擎一致：温度 0 = 真正贪心，top-p 不在 (0,1) 时传 1.0，重复惩罚 ≤ 0 时传 1.0，min-p / top-k 的 0 即关闭；只有随机种子（-1）留空交给插件。此前随机种子被当成 0 传入、温度 0 实际按 0.8 采样、min-p 0 被替换为 0.05。
- LiteRT-LM 保持 0.18.0：0.20.0 的 classes.jar 以 Java 25（class 版本 69）编译，当前 AGP 8.7.3 的 R8 无法处理，暂不升级。

## 3.1.3

- 进入语音对话：点输入框右下角语音按钮，按钮沿弧线向上飞、放大并变圆，落到语音页光球位置后由光球接手（约 460 ms）；减少动效时直接切换。快捷方式 / 小组件进入不变。
- 平板 / 变体芯片编号映射到同代手机芯片：MT8798→MT6983（天玑 9000）、MT8796→MT6989（9300）、MT8799→MT6991（9400+ / 9500s）、MT8910→MT6993（9500）、MT8795→MT6895（8100）、MT8792→MT6897（8300/8350）；高通平台代号 kalama/pineapple/sun/canoe 等映射到 SM8550/8650/8750/8850。NPU（GenieX / QNN / LiteRT-LM / NeuroPilot）、生图 HTP、推荐档位统一走映射结果，设置里显示「原编号（≈ 手机型号）」。
- 推荐 › 特色模型新增 Hy-MT3 1.8B（腾讯混元翻译，Apache-2.0，Q4_0 约 1.08 GB，第三方 Q4_0 量化）。

## 3.1.2

- 设置 › 模型与加载新增「聊天默认模型」「智能体默认模型」：新建对话按当前模式、打开 / 关闭智能体时自动切到对应模型；不指定或模型已删除时沿用原来的加载逻辑；正在生成时不切换。
- 设置 › 生成新增「思考默认折叠」（默认关）：打开后思考块一出现就是收起的，点开照常；「思考自动收起」不受影响。
- 输入框下方智能体、技能、速度、思考四个按钮统一为 32 dp 高、同样的图标和字号；「+」按钮放大（34 dp，图标 26 dp）。
- 依赖：commons-compress 1.27.1 → 1.28.0。

## 3.1.1

- 回答里的引用编号改成小圆角标签（浅强调色底、无下划线），与前文不换行连接，不会单独掉到下一行；点一下仍打开来源。
- 设置 › 外观新增「应用图标」：默认 / 夜色 / 极光三选一（activity-alias 切换，始终保留一个启动入口）；「+」附件面板改成整齐的图标格。
- 在线搜索模型可找到并下载 MNN 模型（Hugging Face 上 taobao-mnn 的 -MNN 仓库，整仓下载到 MNN 模型目录，CPU / GPU 运行）。
- 思考图标换成恒星加两颗沿 X 形轨道环绕的行星（带小拖尾），转速跟随实时生成速度，结束后淡回静止；标题改为「已思考（用时 x 秒）」，结束时只切换一次；思考中文字为柔和流光（不再呼吸闪烁）；消息操作栏图标统一尺寸与线宽；语音对话页光球更柔、状态文字更短、底部按钮等宽对齐。
- 生图页的结果默认只存在 App 私有目录（历史里照常显示），点「保存到本机」才写入相册；已有图片不迁移。智能体的 generate_image 仍写到工作区。

## 3.1.0

- 提速：角色卡、智能体规则等系统提示算一次存到存储，新对话直接读回，首字更快（设置 › 模型与加载可关；只限 GGUF 的 CPU / GPU，NPU 不用）。
- 自动调线程：没手动指定线程时，前几次回复自动试出这台手机跑这个模型最快的线程数（设置 › 模型与加载可关）。
- 测速：加长提示预填充与前后温度，结果可一键复制。
- 聊天附件与知识库支持 PDF（文字版）、Word、Excel、PPT、OpenDocument（docx / xlsx / pptx / odt / ods / odp）；GBK 等中文编码的 txt 自动识别。扫描版 PDF 与老 .doc / .xls 不支持。
- 新增依赖 PdfBox-Android（Apache-2.0），见设置 › 关于 › 开源许可。

## 3.0.1

- （r3，versionCode 303）简约风格顶栏去掉胶囊下的遮罩，只盖状态栏；外观页「界面风格」单独成组、去掉重复前缀，「主题」行改名「明暗」，配色、灵动岛、纯色背景、动态混色换成各自的图标；只有一行的分组不再重复标题（MCP、浏览器、音色编号、对话文字大小）。
- （r3）输入框长按出的「粘贴」浮条会跟着输入框移动，键盘收起、打字或离开输入框时自动收起，不再挂在屏幕上。
- （r3）知识库引用：同一句里重复的 [1] 只留一个并改成上标；回复写了编号时只列真正引用的那一段；出处改成和网页来源一样的一行小胶囊。
- （r3）主页模型、角色卡片收起途中就能再点开，不用等动画走完。
- （r4，versionCode 304）简约风格顶部连状态栏那一块也不再遮挡。
- （r5，versionCode 305）导入的生图模型，文件夹名跟 App 里的名字一致；改名时文件夹一起改（旧模型改一次名即可）。
- （r2，versionCode 302）图标与文字再分层：箭头、回复下方操作、侧栏搜索与置顶、删除等图标保持原来的浅灰，不随小字一起加深；页面说明退到三级灰，与分组标题拉开；回复里一、二级标题上方留白加大；工具箱卡片名称加粗、用途退后；17 条设置说明精简（7 种语言）。
- 视觉层次优化：说明、时间等小字更清楚；分组标题、模型名、列表选中项更醒目；回复下方的操作按钮更低调，正文更突出；当前已加载的模型用强调色标出。

## 3.0.0

- AI 工具箱（侧栏）：生图、悬浮窗、文本转语音、语音转文本（按住说话，可选识别模型）、找文件。
- 悬浮窗：点小球弹出菜单——屏幕翻译（译文盖在原文上）、识屏、问 AI（带上剪贴板，可搜索）；闲置贴边半隐，拖到底部关闭。
- 灵动岛：左下角显示下载、生图、加载进度，生图完成弹出大图（设置 › 外观可关）。
- 设置 › 主页布局：拖动排列主页按钮；顶栏按钮在顶栏内换位，输入框按钮可在两排间互换，每排最多 4 个。
- 设置 › 提示词：可改写全部提示词（混元翻译除外）。
- 新界面风格「液态玻璃」；桌面小组件与长按图标快捷方式。
- 一步上手：推荐模型一键下载，下完自动加载；没选默认模型时发消息也会自动加载。
- 生图：尺寸按模型给出，提示词一键整理；看图页重做，可缩放，可高清放大 2×/4×（首次下载 18 MB 模型）。
- 对话附件可直接拍照；对话里可直接编辑当前角色。
- 下载页：同一模型的 GGUF / MNN 合成一张卡。
- 语音聊天改为免提；语音输入逐字打出。
- 说「打开手电筒」「亮度调到最高」等，只在这一句临时调用手机工具。
- 外观：音效与振动、关于页、品牌标志、动效更新；等待时轮换闲言碎语（可关），还藏了彩蛋。
- 修复：语音输入后光标跑到开头；按压反馈是方形；内存足够也提示「内存偏紧」；「思考」关不掉；混元翻译复读。
- 修复若干闪退与权限问题。

## 3.0.0 Beta2

- （r2，versionCode 287）加载模型时在其他页面顶部的灵动岛显示进度；对话页加载模型时不再显示闲言碎语；语音聊天只保留免提（去掉按住说话）；内存足够时不再误报「内存偏紧」；关于页混色更柔和；悬浮窗往屏幕外推一点松手即可半隐，修复 ✕ 显示成方块；更新历史展开时不再闪过黑影。
- 关于页卡片背景改为动态流动混色并加描边，版本号换新样式。
- 侧栏拖动对话更连贯：拿起时略放大、随拖动轻微倾斜，邻近对话让位更跟手，松手软着陆。
- 更新历史改为每版一张卡片，旧版本折叠成一行。
- 悬浮窗：展开有动画；闲置约 1.5 秒后贴边半隐，点一下弹回；拖到底部 ✕ 松手关闭。
- 工具箱 › 语音转文本 可选识别模型；存储空间页精简。
- 修复：语音输入结束后光标跑到开头；图标按压反馈是方形。

## 3.0.0 Beta1

- （r2，versionCode 285）修复关于页闪退；工具箱改为方块网格并精简，悬浮窗精简为 AI 翻译 / 识屏 / 问 AI；语音输入逐字听写。
- AI 工具箱（侧栏）：生图、悬浮窗、文本转语音、语音转文本、找文件。
- 悬浮窗：屏幕边上的小球，在任何应用上 AI 翻译、识屏讲要点、问 AI；需「显示在其他应用上层」权限，识屏需开 IRIDIS 无障碍。
- 找文件：按描述在下载、文档、相册里找文件；装了知识库嵌入模型（如 EmbeddingGemma）时按意思找。
- 应用内灵动岛：下载、生图、加载模型时在顶部显示进度，点开看详情、可直接停止（设置 › 外观 可关）。
- 语音聊天两种模式（自由对话自动断句 / 按住说话，Beta2 起只留免提）与新的进入动画。
- 可自定全部提示词（设置 › 提示词）：智能体规则、语音风格、翻译、AI 补全提示词、悬浮窗等，一键恢复默认。
- 新界面风格「液态玻璃」（设置 › 外观 › 界面风格）。
- 桌面小组件与长按图标快捷方式：新对话、语音、生图、工具箱。
- 音效与振动重做：更柔和的提示音，线性马达机型用合成振动。
- 等待时的闲言碎语与彩蛋（可关）。
- 品牌 v6：新标志与 IRIDIS 字标，关于页改为卡片。

## 2.7.6

- 侧栏历史对话长按：去掉 2.7.4/2.7.5 的浮动菜单（置顶 / 重命名 / 复制 / 分享 / 多选 / 删除）。按住不动到长按时长 → 震动并直接进入原有多选（顶栏「已选 1 项 / 全选」，底栏 置顶 / 分享 / 重命名 / 删除），按住时就显示；之后手指移动超过 touchSlop → 退出多选、该条跟手拖动排序，松手结束；不移动松手 → 留在多选。长按时长前移动 = 正常滚动。「复制全文」只在菜单里，随菜单移除；单条删除确认框（只由菜单打开）及其两条字符串一并移除。
- （2.7.6 重出，versionCode 282）侧栏拖动打磨：拖动中不改顺序，拖动行浮起按手指画，邻行动画让位；贴边自动滚动；松手归位动画；顶栏固定高度，拖动退出多选无「已选 0 项」残影。
- （同上）拖动排序后仍保留日期分组标题（今天 / 昨天 / 7 天内…），组内按自定义顺序，拖动只在同一组内放置；以前首次拖动松手后切成平铺、标题全部消失。
- （同上）修复回复被卡住看门狗停止时已流出的正文消失（正文只在流式状态里，被清掉后消息内容为空；现在先写回消息）。
- （同上）修复低内存机型启动预加载被系统杀掉后每次启动重来：系统报低内存、内存预检明显不够，或上次进程死在加载模型途中且这次仍不宽裕时，跳过启动预加载并提示，可手动加载。
- （2.7.6 再出，versionCode 283）侧栏拖动行跟手：拖动行画在列表上方浮层，按列表视口坐标跟踪手指（夹在视口内），原行留透明空位并钉住收手势；贴边自动滚动只记滚动量，落点按同帧布局在内容坐标重算；松手从浮层位置归位。
- （同上）新增「对话文字大小」（设置 › 外观）：85%–130%，5% 一档，默认 100%，存 AppSettings.chatTextScale；通过 LocalChatTextScale 只缩放对话正文（用户 / 助手气泡、Markdown 含代码块与表格按比例、思考块、输入框与占位、翻译与排队气泡），其余界面不变；设置页带即时预览。新增 ChatTextScaleTest。

## 2.7.5

- 修复侧栏长按对话无法弹出菜单：长按不动松手弹出菜单（置顶 / 重命名 / 复制全文 / 分享 / 多选 / 删除），条目不再被抬起移动；长按后手指移动超过 touchSlop 才进入拖动排序，起拖不跳位；短按打开、列表滑动照旧。

## 2.7.4

- 侧栏历史对话长按：长按不动松手弹出菜单（置顶 / 重命名 / 复制全文 / 分享 / 多选 / 删除）；长按后手指移动超过 touchSlop 才进入拖动排序（2.7.0 Beta3 起任何细微抖动都算拖动，菜单打不开）。
- 按住说话 / 识别中右下胶囊保持语音样式，识别文字写进输入框也不变成「发送」，松手定稿后才按文字切换。
- 按住说话有文字时「正在听」提示原地淡出（不占高度，输入框不跳）；上滑取消时「松开取消」以叠层盖在输入框上；输入框为空时与之前相同。
- 智能体（联网搜索等）：已流出的正文不再被静默重试清空。模型把历史里的工具日志抄进回答时，去掉日志后仍有正文就直接采用；未知工具 / 必选工具被拒的静默重试、格式无法识别的重试，之前已显示的正文保留在下一张工具卡片上方或并入最终回答。
- 思考块：折叠 / 展开动画恢复（之前贴底自动滚动被当成用户滚动，动画总是直接跳到终点）；生成中的思考标题轻微呼吸 + 流光，标题切换淡入淡出。

## 2.7.3
**本版未在真机测试。**

- 修复语音输入边说边出字时文字被遮住看不到：按住说话时输入框里有识别文字（或原有文字）就保持可见（仍只读），「正在听 / 松开取消 / 识别中」与音量条缩成输入框上方一行小字；输入框为空时保持原样。
- 修复部分模型（如 35B-A3B）在聊天界面无法打开深度思考：模板只带 enable_thinking 等开关时思考按钮不再是灰的（与设置页一致），开关经原有路径传给引擎，关闭时仍隐藏推理。
- 修复语音模型文件无读取权限时闪退：模型放在公共目录（如 Download/IRIDIS/voice，重装后文件属主变化）读不了时，onnxruntime 在原生构造里抛 EACCES 直接闪退；现在创建语音识别 / 合成对象前先试读每个模型文件，读不了就提示「语音模型文件无权限读取，请在设置里重新导入或授予文件访问权限」。

## 2.7.2
**本版未在真机测试。**

- 设置导出 / 导入（设置 › 备份与日志）：导出为一个 JSON，带 schemaVersion 与应用版本号，含应用设置、智能体与记忆选项、各模型参数、角色卡（card.json，不含头像等资源）；不含模型文件，API 密钥默认不导出（可选），本机存储授权与路径不导出。导入按 schemaVersion 逐版迁移，未知字段忽略，类型不对的单项跳过；同 id 角色卡覆盖。
- 知识库编码：txt 等文本先看 BOM（UTF-8 / UTF-16LE / UTF-16BE），再判断无 BOM 的 UTF-16，UTF-8 严格校验不通过时改用 GB18030（含 GBK），读出来常用简体字很少而 Big5 能解码时按 Big5。修复导入 GBK txt 显示「没有可读的文字」。
- 知识库大文件：txt 等文本上限 4 MB → 32 MB（与 EPUB 相同），按段流式解码切片，一个文件最多收录 800 万字（超出部分不收录，文件行显示「只收录前 800 万字」）；导入时边读边写，超过上限的文件弹窗列出名字与原因，文件夹里超限的文件在列表下方提示，不再静默跳过。BM25 索引改为词表 + 紧凑数组，大文件更省内存。
- 知识库检索：问题先去掉「知识库里 / 关于 / 怎么描述」一类说法再取词，片段原样含问题中的整词（如「分院帽」）加分；按片段排序，多个文件命中时先各取最好的一段；向量与关键词融合（RRF）时关键词强命中不再被向量分数挤掉；注入模型的资料带书名与文件名（「《书名》（文件 · 第 n 段）」）。
- 向量索引记录嵌入模型：知识库向量文件头存模型 id、模型文件指纹（大小 + 头尾 SHA-256）与维度；与当前模型不符时旧向量作废、自动重建（嵌入模型一行显示「嵌入模型已变，重建向量」），重建完成前只用关键词检索。旧格式向量文件同模型时照常使用。
- 意外退出弹窗（群友反馈每次打开都弹「被系统强制结束」）：只在崩溃 / 原生崩溃 / ANR，或被杀时应用处于前台或可见（importance ≤ VISIBLE）时弹；后台 / 缓存态被杀、PSS 与 RSS 都为 0 的 SIGNALED 9、用户主动结束只记日志（files/exit-log.txt，最近 50 条，存储空间里可清理）。新增设置「崩溃后显示报告」（默认开），弹窗里的「不再提示」即关闭此项。
- 统一任务进度：生图进度改由公共的 TaskProgress 提供，通知、超级岛、生图页都读它（以后应用内灵动岛、语音、悬浮窗可直接挂上），行为不变。

## 2.7.1
**本版未在真机测试。**

- 生图 LoRA：导入 .safetensors LoRA（kohya、diffusers / PEFT、LyCORIS LoKr / LoHa），导入时只读文件头校验，不合适直接说原因（不是 LoRA、完整模型、只有文本编码器部分、认不出结构、视频模型、权重类型不支持），并按键名与交叉注意力宽度判断适用结构，只在结构匹配的底模上列出；强度 0–2（步长 0.05）；少步数（Turbo 一类）LoRA 开启时步数换成它的步数，可手填。GPU / CPU（sd.cpp）路径用 sd.cpp 自带 LoRA；NPU 模型权重编在 QNN 上下文里，显示「NPU 模型不支持 LoRA」。
- 生图实时预览：每步把当前 x0 估计的潜变量线性映射成低清图（不跑 VAE），配合停止按钮。NPU 路径（两种 Anima 包、SD1.5）在 Kotlin 采样循环里算；GPU / CPU 路径用 sd.cpp 的 PREVIEW_PROJ。
- libiris_sd.so 重编（只改 JNI：新增 nativeGenerate2 传 LoRA 与预览回调、nativeAbi），托管分支改为 sdlib-3e92bf9-c，首次用 GPU / CPU 模型时会重新下载一次（约 68 MB），旧库自动删除。
- 生图低内存模式：未手动设置时按本机内存决定（低于约 9.5 GB 默认开）；NPU 路径分阶段：文本编码器用完即放（原有），去噪时不加载解码器，解码前先关掉扩散图再加载解码器。
- 生图挂后台：生成跑在应用级作用域并由前台服务承载，离开生图页 / 切后台不中断，回到生图页接上进度；通知实时进度、停止按钮、点开回生图页，完成后（不在生图页时）带缩略图；HyperOS 附焦点通知参数（超级岛），Android 16 用 ProgressStyle 实时进度，系统不支持时为普通进度通知。
- 第三方说明：预览系数与 LoRA 头检查思路参考 hexanima（MIT），见 third_party/NOTICE 与应用内开源许可。

## 2.7.0
**本版未在真机测试。** 正式版，汇总 2.7.0 Beta → Beta3，并新增下列三项。

- 修复：输入框「思考」按钮对部分模型不生效（群友反馈：有的开不了、有的关掉后仍输出「已深度思考」和思考内容）。按钮与设置项（模型自己的思考设置优先，否则全局）始终一致；关闭时请求按模板关闭推理（空思考块 / enable_thinking=false / gpt-oss 低档），用系统旗标切换思考的模板（`/think`·`/no_think`、`detailed thinking on/off`）自动补旗标，这类模型的按钮也不再是灰的；关闭后模型若仍写出推理，不显示、不保存，也不显示「已深度思考」。模板强制先思考的模型（无开关）关闭时提示「这个模型总会先思考，关闭后只隐藏思考过程」。
- 语音输入边说边出字：按住说话时用 VAD 分句，说完的句子定稿、正在说的句子每 0.7 秒重新识别，实时写进输入框并持续修正；松手后仍整段识别一次作为最终结果。SenseVoice / Paraformer / Zipformer CTC 支持；Qwen3-ASR（大模型、解码慢）保持松手后识别。
- 长按消息文字的选择菜单改为 App 自己的深色胶囊工具条：复制、全选、引用（作为 `> ` 引用填进输入框）、朗读（现有 TTS）、翻译（现有翻译，结果弹窗显示，可引用）、分享。输入框里的选择菜单仍是系统默认。
- 汇总 Beta → Beta3：生图通用导入（SD1.5 / SDXL 单文件、SD3.5、FLUX.1 等，自动识别文件用途）与生图页精简；NPU 包新增第二种布局、调度偏移；生图词库 335 条可管理；智能体计算器工具、链接直接读网页、同图不再出现两次；GPU 崩溃后安全关闭并可重新检测；识图 CPU / GPU 选择；流式输出更省电、停止时工具立即中断；设置页统一标题样式与多处排版精简；提议记住支持英文、记忆开关与智能体记忆工具统一；侧栏对话拖动排序；注入模型的提示词简短直接、不加免责声明。

## 2.7.0 Beta3
**本版未在真机测试。**

- 提议记住（「＋ 记住？」）支持英文句子（如 "I prefer short answers"、"My birthday is …"、"From now on …"），问题、假设、转述与请求句同样不提议；记住后的提示与「关于你 / 记住的事」7 种语言显示。
- 长期记忆开关与智能体记忆工具统一：开关只看「长期记忆」本身，关掉后智能体拿不到记忆工具，进行中的回复里再调用也会被拒绝，不写入。
- 生图导入：压缩包损坏或没下载完整（zip 解压出错、文件提前结束）时提示「压缩包损坏或没下载完整，请重新下载」，不再显示原始报错。
- Lite 版编译检查通过。
- Anima NPU 导入模型的生图「高级」新增「调度偏移」（1.0–6.0，步长 0.5，默认 3.0），每个导入模型单独保存。
- 侧栏对话列表：长按后拖动可调整顺序，顺序保存在 order.json；新对话排在最上面，置顶对话仍在最前（只在同组内拖动）。长按不拖仍进入多选。
- 文案：编辑角色页去掉内置世界书状态行；NPU 模型加载识图投影时提示「这个模型在 NPU 上只能聊天，识图请切到 GPU / CPU」；更新日志中较早的 Anima 条目改为中性表述。
- 注入模型的提示词改得更短更直接：智能体规则改为「直接、完整地回答，不加免责声明、自查或含糊其辞」，去掉重复的「只在需要时调用工具」；长期记忆提示去掉「可能过时」改为「冲突时以用户当前说法为准」；知识库参考资料说明压成一句；非中文界面的回复语言提示缩短。工具调用格式不变。

## 2.7.0 Beta2
**本版未在真机测试。**

- 新增：智能体计算器工具 calculator（纯 Kotlin 安全求值：+ - * / % ^、括号、小数、科学计数法、阶乘、sqrt / sin / cos / tan / log / ln / abs / pow 等，常量 pi、e），提示词要求凡涉及数值计算都调用。
- 工具调用解析小幅放宽：正文里夹着的 `{"name": "<已注册工具>", …}` JSON（前后有文字、没有代码块）也会被识别。
- 修复：智能体生图时同一张图在工具卡片和回复正文里各出现一次，现在只在工具卡片里显示。
- 修复：一次 CPU 加载崩溃后 OpenCL 被永久关闭，GPU 选项提示「本机没有可用的 OpenCL 驱动」。现在提示为「上次加载崩溃后为安全关闭了 GPU」，模型设置的后端处可「重新检测 GPU」（清除记录并重新探测，必要时提示重启应用）；真没有驱动时仍显示原提示。
- 性能：流式输出不再每个 token 重扫整段回复；工具调用结束检查只在可能闭合的片段触发，思考解析、语音分句按帧节流。热路径正则改为预编译。
- 停止生成时工具线程可被中断（浏览器等待、网络读取立即结束）。
- 设置 › 模型与加载：「识图用 GPU」开关改为与上方后端相同的分段选择「识图（mmproj）」CPU / GPU（默认 CPU，沿用原设置值）；说明普通 GGUF 在此选择，NPU（GenieX）模型的识图由 GenieX 自动处理。
- 智能体权限确认改用 IrisDialog；主题外写死的颜色、自写动画参数改为主题色与 IrisMotion。
- 界面：设置子页去掉大标题，统一为返回键 + 居中标题；模型与加载把 NPU 运行库与 GenieX 合为一节「NPU（高通）」，副标题只写版本；上下文·记忆·知识库进度条底轨变浅、接管说明改为「对话由开发者选项接管，智能体仍按此项」（原为写死的中文）；关于页简介压短、llama.cpp 显示实际提交 785322d（原误写 v1.0.0）；看懂模型「拆开看」改为对齐的两列；生图中占位由多色流动改为主题色单色柔光扫过；性能浮层加不透明底与细边。7 种语言同步。
- 修复：智能体 kb_search 检索不计入「本周引用」；「我喜欢…，帮我…」这类请求句被提议记住；长期记忆关闭后 @ 菜单仍列出记忆工具；自动整理估算固定部分时把未提供的工具（记忆关闭、无生图模型）也算进去，导致提前整理。
- 生图词库：内置标签由 36 条扩充到 335 条（新增人物、场景、色调氛围分类，中英对照，仅通用词）；标签行加「管理词库」：搜索、按分类筛选、逐条编辑 / 删除、添加、恢复内置，编辑内置标签视为覆盖原条目，自定义存 filesDir/imagegen/tags.json。
- 生图「扩写提示词」改名「AI 补全提示词」，开关副标题说明「用当前聊天模型把简短描述扩写成详细英文提示词」；未加载聊天模型时副标题与生成区明确提示只会补常用画质词。
- 编辑角色页：去掉各输入框占位说明、头像旁说明、绑定说明与「高级」副标题，只留字段标题；页面内容从顶栏下方开始，不再在返回 / 标题 / 保存下透出文字。删除不再使用的 9 个字符串（7 种语言）。
- 思考档位（长按「思考」）弹出框：外围加透明边距、改用与菜单相同的玻璃面与阴影，不再被弹窗窗口裁成方形阴影。
- 生图导入的 Anima NPU 包新增支持另一种常见布局：clip.bin、unet_part1.bin、unet_part2.bin、vae_decoder.bin、token_emb.bin、tokenizer.json、tokenizer_t5.json（QNN 2.28，HTP v75 编译，1024×1024；8 Gen 3 及更新芯片可选）。可多选包内文件或直接选整包 zip（只解出认得的文件）。输入输出按文件内图信息对接。
- 修复：小模型把整条链接（或 github.com/… 这类域名路径）交给 web_search 时，必应返回无关结果；现在直接改为读取该网页，工具说明也写明有链接就用 web_fetch。
- 代码整理：package 与目录对齐、全限定名改 import、注释去掉版本号前缀、读源码文字的测试删除、测试目录按功能分组（对照表见 docs/dev/test-layout.md）。

## 2.7.0 Beta
**本版未在真机测试。**

- 通用导入：导入对话框去掉按模型牌子列的架构按钮，改为一次多选全部文件；读文件头（safetensors JSON 头 / GGUF 元数据与张量表）判断每个文件是单文件模型、扩散模型、LLM / T5 / CLIP-L / CLIP-G 编码器还是 VAE，NPU 包按文件名识别。默认步数 / CFG 按识别结果填，可改；导入前粗估内存，放不下直接提示。
- libiris_sd.so 新增 nativeLoadEx（model / clip_l / clip_g / t5xxl 路径），SD1.x、SDXL 单文件与 SD3.5、FLUX.1、Chroma 等可导入；sd.cpp 仍为 3e92bf9。arm64 主机用 scripts/build-sd-native-arm64host.sh（clang-19 + NDK r27c sysroot）编译。新库需上传到 tag sdlib-3e92bf9-b。
- 生图页：提示词下面直接是尺寸，负面提示词、扩写、步数、CFG、种子、低内存、参考图收进「高级」；生图自检折叠；没有模型时提示先下载或导入。已导入模型卡片不再标注架构名。
- 修复：Qwen 分词器正则用了 Android 不支持的 UNICODE_CHARACTER_CLASS，类初始化失败，NPU 包生图报「b3.i0」（混淆后的类名）。

## 2.6.12 Beta
**本版未在真机测试。**

- 新增 Anima NPU 导入：骁龙 8 Elite（HTP v79）上用 NPU 生图。导入时多选 NPU 包里的文件（text.bin、part0–3.bin、dec.bin、qwen/t5 词表 .raw、两个 tokenizer.json），复制进模型目录。
- 新引擎 AnimaQnnEngine（Kotlin，基于现有 libiris_imagegen QNN 运行器）：Qwen BPE + T5 Unigram 分词（ComfyUI 权重语法）、CPU 查词表 → text.bin → 四段扩散 × 步数（Euler，shift 3 simple）→ dec.bin。CFG 固定 1，负面提示词不生效；单尺寸包固定 512×512，多尺寸包（ms/）按宽高比挑最近的尺寸。
- 运行库优先用 GenieX 的 QNN 2.50.40（与包同版本），没有再用 QNN 运行库。
- libiris_imagegen.so 全新编写（只依赖 QNN 公开头文件，不再含第三方非商用代码）：新增按名字打开多图文件；没有打开的图时可切换运行库目录；不依赖 C++ 标准库。arm64 主机用 scripts/build-imagegen-arm64host.sh 编译。
- 许可清理：不再提供非商用资源的下载（Anything V5 NPU 版、Matcha 标贝、Piper 小雅、ZipVoice 音色克隆）；已下载的照常可用、可删除。
- 更新历史文案精简。

## 2.6.11
**本版未在真机测试。**

- 导入界面去掉「文件自备、许可自负」类提示（用户要求）：对话框说明只留「选架构和主模型（.gguf / .safetensors）」，导入卡片副标题改为格式，已导入模型标签「自备文件」改为「已导入」（7 种语言）。

## 2.6.10
**本版未在真机测试。**

- 生图模型列表调整：Anima 改为通过「导入模型」使用（移除 ImageCatalog.ANIMA_TURBO 下载项）。旧目录 anima-turbo/ 加入存储页隐藏目录可删除；导入预设仍可复用其中的 qwen_image_vae 与共享的 Qwen3-0.6B-Base。
- 导入说明文案去掉模型牌子（7 种语言）。

## 2.6.9
**本版未在真机测试。**

- 新增生图「导入模型」（生图页模型行末尾）：导入 .gguf / .safetensors 文件。架构预设 Anima / Z-Image / FLUX.2 Klein 4B（各带默认步数与 CFG，可改）；文本编码器与 VAE 默认复用同一模型目录里已下载的（Qwen3-0.6B / Qwen3-4B、qwen_image_vae / ae / flux2-vae），没有就一起选文件。复制时校验扩展名与文件头（GGUF 魔数 / safetensors 头），进度在导入卡片上；文件放到生图模型目录 imp-xxxx/，清单 filesDir/imagegen/imported.json（:imagegen 进程同样读取）。引擎库 libiris_sd.so 没下过会自动补下。导入的模型可改名、删除（只删自己的文件，复用的不动），智能体 generate_image 与本地 API 同样可用。仅限 diffusion + LLM 文本编码器 + VAE 三件套：现有 JNI 只传这三个路径，SD1.5/SDXL 单文件与 FLUX.1（clip_l+t5）需要改 JNI 并重新托管库，记入交接。
- 修复智能体页（GUI 智能体一行）在无障碍未连接时每次重组都在主线程尝试重开无障碍并最多 sleep 2 秒；页面改为只读检查，「开始」时的检查移到 IO 线程。
- 精简：删除未引用的 118 条文案（7 种语言，含 full/lite 源集检查）与死代码 rowIconSlot。审查报告 docs/dev/audit/2.6.9-audit.md；新增 ARCHITECTURE.md、GLOSSARY.md。完整审查（拆大文件、重命名测试、统一组件与动画）放到 2.7.0。

## 2.6.8
**本版未在真机测试。**

- 新增生图「扩写提示词」（生图页提示词下方，默认开；与智能体共用设置）：提示词较短时（少于约 40 个词、未含质量词）自动扩写。生图页先用已加载的文本模型改写（不思考、最多 256 token、45 秒超时，在卸载文本模型之前完成），失败/超时/没加载模型时用规则模板补质量词；用户没填负面词时补默认负面词（CFG>1 才生效）。结果下方显示实际用的提示词。标签风格模型（Anima、Anything V5）按 Danbooru 逗号标签扩写。调研结论见 docs/dev/roadmap/imagegen-prompt.md。
- 新增生图提示词标签库：主体 / 风格 / 光线 / 构图 / 画质 / 负面六类内置标签（中文名 + 英文 + Danbooru 写法），点一下追加到提示词（负面类追加到负面词）；「+」添加自定义标签，长按删除（内置的是隐藏，「恢复内置」找回）；存在 filesDir/imagegen/tags.json。智能体 generate_image 可用 list_tags=true 读取标签库挑词。
- 新增生图「低内存模式」（生图页参数里，默认关；智能体与本地 API 生图同样生效）：长边限 768（等比缩、16 对齐）、sd.cpp 的 VAE 也放 CPU（权重留在 mmap，不复制进 Vulkan 缓冲）、每张生成完立即释放全部权重、生成前总是先卸载文本模型。借鉴 Local Dream 的思路，未使用其代码。更彻底的原生层做法（params_backend=disk 分阶段丢弃文本编码器、max_vram 预算）需要改 JNI 并重新托管 libiris_sd.so，记入交接。
- 实验：新增 Anima 生图（2B 动漫 DiT）。用现有 libiris_sd.so（stable-diffusion.cpp 3e92bf9）走「主模型 + 文本编码器 + VAE」三件套，8 步、CFG 1。
- Edge0-8B-A1B：评估后不接入（8B 是 Ling 3.0 / bailing_moe_v3 架构，与 35B 完全不同，上游 edge0-infer 尚未支持），结论见 docs/dev/roadmap/edge0-eval.md。

## 2.6.7
**本版未在真机测试。**

- 修复下载时界面卡顿：下载进度回调原来每 1 MB 推一次状态，快网速下每秒几十次整页重组；现在同时要求间隔 ≥200 ms（ProgressThrottle，分块多线程安全）。下载页里「嵌入模型是否已下载」「语音包大小」原来每次进度刷新都在主线程逐卡读磁盘，改为 IO 线程、只在列表或下载状态变化时算。
- 下载测速收敛：自动选源按「源 + 仓库」只测一次，同时开始的多个文件/分块共享同一次测速；测通的结果本次 App 运行期复用，测不通的 10 分钟后才重测（原来不通的源每个文件都重测，HF 在国内必超时，于是连接数远多于文件数）。MNN 仓库列目录本身就是测速，结果也记下复用。下载详情第二行显示「测速 魔搭 120 ms · hf-mirror 380 ms · HuggingFace ×」；logcat 标签 IrisDl 分「测速」「下载」两类。
- 修复模型已在「下载/IRIDIS」却仍提示更改位置：模型位置改为看设置里选的工作区位置（下载/自定义 → 跟随 Download/IRIDIS），不再看工作区启动时实际解析到哪（启动时存储没就绪或探测失败一次会退回私有目录，模型页就一直提示）；路径比较统一 /sdcard、/storage/self/primary 等别名；可写探测改用每次不同的临时文件名（重装后旧的 .iris-probe 属于别的 uid，写不进会被误判不可用）。
- 生图等待框：颜色原来按整格跳变（每秒突变一次，看着闪），改为调色板上连续插值，三个光斑沿圆周转，淡出到同色透明（不再发灰/露方框）。
- 新增「思考自动收起」（设置 › 外观 › 聊天内容，默认关）：开启后正文开始输出时收起思考块，之后可手动再展开。
- 新增智能体「先问清楚」（设置 › 智能体，默认开）：系统提示多一条规则——任务或生图请求缺关键信息（内容、风格、尺寸、哪个文件…）时先问 1–2 句再动手，清楚的请求直接做。
- 新增「过热暂停」（设置 › 性能，默认 45°C，可调 38–55°C 或关闭；Edge0 与 llama 等所有引擎通用）：到上限后当前回答照常说完，新的生成先「降温中」等待，降到上限 −3°C 自动继续；可选「到上限立即停止」。接近上限（−2°C 内）时少算：思考上限收紧到低档（1K）、gpt-oss 类降到低档、单次最多输出 1024 token。不做降线程/限速（用户实测降温效果差）。原「温度限速」设置保留不变（默认关）。
- 性能浮窗温度按上限标色：接近上限橙色、到上限红色，降温中标出。
- Edge0：生成结束后在 logcat（IrisEdge0）打出专家缓存命中与预取统计（需求/命中/读取量、预取发起/迟到/丢弃）；edge0-infer 默认 expert_read=cached、routing=predicted，没有发现重复读取的配置，未改默认值。

## 2.6.6
**本版未在真机测试。**

- 下载模型 › 推荐：对话 / 特色模型 / 生图分组内按「模型系列名 → 下载大小」排序。系列名取模型名里参数量之前的部分（Gemma 4、LFM2.5、Nanbeige 4.2、Qwen3、Qwen3.5、Edge0…），自然序比较、数字按数值（Qwen3 < Qwen3.5）；同系列从小到大；同名的 MNN / GGUF 两版仍挨着。同系列连续两张以上的卡片上方加一行系列小标题。分组、折叠「展开全部」、从别处跳到卡片详情（看推荐 / 知识库嵌入模型）不变。语音 / 翻译 / 嵌入保持原顺序（按类别）。
- 已下载模型列表仍按用户拖动的顺序；存储页仍按占用从大到小（原有逻辑，未改）。
- 修复：Edge0-35B 卡片误显示「内存可能不够」。Edge0 专家从存储流式读取，内存提示改按运行内存约 3 GB 估算（作者数据，未实测），不再按 22 GB 文件大小；其它模型不变。

## 2.6.5
**本版未在真机测试。**

- 实验功能：接入 Edge0-35B（Edge0 团队，Apache-2.0；Qwen3.6-35B-A3B 底座 + int4 + Recover-LoRA + prerouter，专家从存储按需流式读取）。引擎 edge0-infer（自带 ggml 0.24.0）编成独立的 libiris_edge0.so（约 3 MB），除 JNI 入口外全部符号隐藏，与 libiris_llama 的 ggml 互不干扰；仅 arm64 且 CPU 支持 i8mm/bf16/dotprod/fp16 的机型（骁龙 8 Gen 2 / 天玑 9200 及以后）才加载，其它机型下载、导入、加载时都提示「本机不支持」。
- JNI 封装 open_runtime / load_model / create_session / generate：流式输出回答、思考（转成 <think>，沿用折叠显示）与原生工具调用（转成 <tool_call>，智能体可读）；支持停止、重置会话、卸载。
- 推荐列表「对话」新增「Edge0-35B（实验）」：整个资产目录下载（约 22 GB，HuggingFace WWRJ-2025/Edge0-35B-IRIDIS，hf-mirror 同步；分块下载 + sha256）。也可用「导入文件夹」选已转换好的资产目录（含 model.json、assets.tsv、base/lora/prerouter.gguf）。资产由官方 make_assets.py 从 Edge0/Edge0-35B-A3B-preview 原始权重转换并通过 check 校验。
- 作者公开的骁龙 8 Elite 数据不是我们的实测，未列入应用。

## 2.6.4
**本版未在真机测试。**

- 模型页「看懂模型」重排：顶部目录点击跳到对应小节；「怎么读模型名」用拆解示例（Qwen3.5 | 9B | Instruct | Q4_K_M | .gguf）；末尾新增术语表（A→Z）；文案缩短。GGUF / MNN / 量化 / MoE / 无审查 / 内存档位等条目带「看推荐」直达下载页对应卡片；对话类推荐卡片详情加「看懂这些术语」跳回科普页对应小节（MoE 卡 → MoE，GGUF → 量化，其余 → 格式）。中英文内容，其余语言用英文。
- 本地 API 识图：/v1/chat/completions 的 content 支持 image_url（data URI / base64 / http(s) 链接，单张 ≤10 MB，每条消息 ≤4 张），Ollama /api/chat 支持 messages[].images；图片按「识图清晰度」缩放后交给已加载的识图模型（与应用内聊天相同：只看最新一条带图消息）。模型不能识图时返回 400。请求体上限 8 → 16 MB。
- 本地 API 新增 POST /v1/images/generations：走生图（模型取 设置 › 智能体 › 生图，可用 model 指定 id；size、n≤4、seed、steps、negative_prompt、cfg_scale），返回 b64_json（response_format=url 时给 data URI）；内存不够时按「先卸文本模型」设置处理。
- 本地 API 新增 POST /v1/audio/speech：走应用当前朗读音色（voice 参数忽略），speed 0.25–4（实际限 0.5–2），输出 WAV 或 PCM。
- API 设置页示例下方注明以上端点。

## 2.6.3
**本版未在真机测试。**

- 聊天记录全文搜索：侧栏搜索除标题外也搜消息正文（不含思考过程），多个词用空格分隔、需同时出现；结果在「消息中」分组列出，命中片段高亮，点一下打开对话并跳到那条消息。
- 会话多选分享：侧栏长按进入多选，底栏新增「分享」，可选 Markdown / 纯文本 / JSON，合成一个文件走系统分享面板（导出不含思考过程）。
- 下载暂停后新增「清除已下载」：确认后删除已下载的分块与 .part 文件（GGUF 的空模型文件夹一并删除），卡片回到未下载。
- 修复（Issue #10）：展开深度思考 / 工具日志时动画没结束就快速滑动，屏幕上半部分文字错乱。淡入不再把整段内容画进离屏缓冲；超过约一屏高的内容直接展开不逐帧长高；智能体「已执行 N 步」改用同一套展开，不再对整列做尺寸动画。

## 2.6.2
**本版未在真机测试。正式版（2.6.0 / 2.6.1 Beta 的内容一并转正）。**

- 修复：MCP 服务工具多时，第 20 个左右往后的开关点了没反应。原因是设置卡片的圆角裁剪让系统按路径判断点击，卡片很高（约 8192 像素以下）时判断失效、点击被丢掉；卡片改为只裁剪绘制，所有长卡片都受益。
- 图片查看页重做：全黑沉浸式，单击隐藏/显示工具栏，双指缩放；底部工具栏 编辑 / 保存 / 分享。
- 图片编辑（输入框里的图片附件）：裁剪、向左旋转、涂鸦（6 色），可撤销；完成后替换原附件。
- 知识库 › 嵌入模型：没下载的模型点一下直接打开下载页里它的卡片。
- 关于：版本号字号调大；隐私说明精简；开源组件版本更新（llama.cpp v1.0.0、MNN 3.6.1、LiteRT-LM 0.18.0、GenieX 0.10.0、sherpa-onnx 1.13.8 等），补上 Bergamot 翻译。
- 智能体生图：等待框改用饱和色并加第二个光斑；单张结果与等待框同为 168dp。

## 2.6.1 Beta
**本版未在真机测试，测试版。**

- 思考档位只留 低 / 中 / 高：短按「思考」开/关，长按只调档位（选了档位会顺带打开思考）。
- 长按「思考」弹出的档位胶囊加了弹出动画，和加模型、加角色等菜单一致（淡入 + 从按钮一侧缩放）；开了减少动效时只淡入淡出。
- 修复：下载嵌入模型后知识库几乎不再引用。以前有向量的段落只看语义相似度，没过门槛连关键词命中也丢掉；现在语义够近或关键词确实命中都算。
- 修复：思考用完（或只思考没回答）后关思考补写回答时，tok/s 只算了补写的几个字，常常不显示；现在两遍合并计算。
- 知识库页「重建索引」和「语义检索」合并到同一张卡片，不再上下贴在一起。

## 2.6.0 Beta
**本版未在真机测试，测试版。**

- 推理引擎升级到 llama.cpp 1.0.0（2026-11-13 正式版，API 稳定），LES 前瞻专家调度与 mmap 预取补丁已重新移植。
- 思考档位：长按「思考」弹出横条，左右滑选 关 / 低 / 中 / 高，松手生效；短按仍是开/关。
  - gpt-oss 用自带 reasoning effort（low / medium / high，思考关 = low）；Spark 用 thinking_effort（低 = low，中/高 = high）。
  - 其它模型（Qwen 等）按思考长度封顶：低 1K、中 4K、高不限；到上限后关掉思考直接写回答。没选过档位时沿用 设置 › 思考预算。
- 修复：Qwen3.5 2B 等默认不思考的小模型（GGUF），开思考没反应；现在开思考时补上 <think>。

## 2.5.9
**本版未在真机测试。**

- 开发者性能浮窗新增温度一行（电池温度，系统广播更新；42 °C 起标红）。
- 下载推荐 › 对话新增 LFM2.5 24B-A2B 无审查版（abenzerps，IQ2_XS，8,516,829,600 字节，LFM Open License）。
- 修复：模型把公式写进反引号（`2^{2m} + 3^{2m}`、`\gcd(2^m, 3^m) = 1`、`m \geq 1`）时按代码显示原始 LaTeX；现在像数学且不像代码的行内代码按公式渲染。另补 \gcd、\lcm、\bmod、\mid 等符号。

## 2.5.8
**本版未在真机测试。**

- 模型与加载 新增「看懂模型」：怎么读模型名、GGUF/MNN/LiteRT-LM/NPU 格式、参数量与内存估算、量化（Q8_0、Q4_K_M、MXFP4 等）、稠密与 MoE、常见后缀、手机能跑多大。
- 对话渲染：行内公式 $…$、\(…\) 与独立公式 $$…$$、\[…\] 转成可读的 Unicode 符号（希腊字母、分式、根号、上下标等），独立公式居中；以前按代码显示原始 LaTeX。
- 对话渲染：超过 40 行的代码块默认只显示前 20 行，点「展开全部 N 行」查看；生成中不折叠。
- 智能体生图进行中：步骤卡片里显示方形占位框（颜色持续流动混色）和进度条，带百分比；卸载/装回模型等无步数阶段显示不定进度。
- 存储空间：存放在应用私有目录的模型标「在应用内（卸载应用会删除）」；正在使用的应用内模型不会被「移到下载文件夹」带走，现在会提示先卸载。
- 修复：MCP 服务工具很多（如 MT 管理器）时，工具开关点了不变。保存改到后台线程，工具描述只裁剪一次；超过 12 个工具默认折叠，并新增「全部开 / 全部关」。

## 2.5.7
**本版未在真机测试。**

- 设置 › 智能体 新增「生图」：可指定智能体生图用哪个模型（默认「自动」，规则同以前）；带参考图而所选模型不支持时自动换一个。
- 生图时内存不够，会先卸载文本模型，生完立即释放生图模型再把文本模型装回（「内存不够时先卸载文本模型」，默认开）；装回要几秒，长对话要重新处理上下文。
- 生图页模型卡片统一宽高，状态行对齐到底部。
- 设置 › 性能与资源 的说明文字精简。

## 2.5.6
**本版未在真机测试。**

- 智能体 › 联网搜索：只留谷歌、必应、自建 SearXNG 三项；问新闻时直接查必应新闻（按时间排序、带日期），不再搜出门户首页；结果卡片不再显示给模型看的英文说明。
- 设置 › 加载选项（Flash Attention、KV 缓存、批大小、mmap、预热）从「模型与加载」移到「生成」，并带自己的「恢复默认」（不动默认后端）。
- 界面精简：模型页底部「模型位置」收成一行（应用内部时右侧直接给「改存到下载目录」）；智能体页技能说明改中文、去掉「内置」标签，工作区只显示路径，已开全部文件访问时隐藏「授权访问这个文件夹」。
- 智能体 › 工具与权限：每个工具的说明改成一句短话（模型拿到的完整说明不变），底部权限说明也精简了。
- 语音 › 克隆音色：去掉「不用克隆音色」一项，上面的朗读模型和下面的克隆音色合成一组单选——点克隆音色就自动取消上面的模型，点上面的模型就自动停用克隆音色；点 ZipVoice 本身会选第一个已存音色（还没有就打开新建）。
- 外观 › 配色 新增「烟雨」（烟雨白 · 淡珊瑚 · 窈蓝）和「云霄」（云霄蓝 · 乳白 · 玫瑰粉）两套，浅色深色都有，色块显示为渐变；默认配色不变。配色一行放不下时可左右滑。
- 上下文长度上限统一放到 512K（模型设置、全局设置、聊天里的上下文菜单）；滑块改为倍增刻度，方便选 4k、8k 这类常用档。
- 下载改为多线程分块：4 路并行、每块 16 MB，单块断线只重下这一块；源不支持分段时退回单线程。`.part` 仍是已完成的连续部分，续传、暂停、换源照旧。
- 下载完成后做 sha256 校验（取 Hugging Face / hf-mirror 的 X-Linked-Etag）；不符则删掉重下，连续不符换下一个源。魔搭没有提供哈希时只按大小校验。
- 聊天里点输入框上方的「132 / 8k」打开上下文菜单，新增「上下文长度」：2k–512k 选一个（不超过模型训练长度，只列当前附近 5 档），存为该模型的设置并自动重新加载模型。
- 新增「风险提示弹窗」开关（设置 › 显示，默认开）：关掉后加载前「内存可能不足」与生图「内存偏紧」不再弹窗，直接加载 / 生成，可能闪退。
- 修复「开了专家按需加载后 GPU 失效」：LES 自动模式在后端是 GPU 时不再开启；手动打开 LES 仍只用 CPU，开关副标题已写明。

## 2.5.5
**本版未在真机测试。**

- 新增「此次更新」：升级后首次打开弹出一次，按新功能（正式 / 实验）与 Bug 修复分组；底部可展开更新历史。
- 新增「更新历史」：设置 › 关于与调试 › 更新历史，列出 2.5.1 起各版本内容。
- 模型可自定义显示名称：模型设置 › 行为 › 名称。只改显示，不改文件名；清空或改回原名即恢复。
- 下载 › 推荐 新增南北阁 Nanbeige 4.2 3B（bartowski Q4_K_M，2.68 GB）：循环结构（22 层跑两遍），比同尺寸模型慢。
- 修复天玑 9500 平板（芯片报 MT8910）被识别为未知芯片：现按天玑 9500（MT6993）处理，可装联发科 NPU 运行库、下载官方 NPU 模型，机型推荐按旗舰。平板版能否跑 NPU 尚未实测（实验）。
- MoE 模型的「专家按需加载」「前瞻专家调度」「激活专家数」从「采样、性能与缓存」折叠里移出，单独成组「专家加载（MoE）」，不用再展开高级。

## 2.5.4
**本版未在真机测试。**

- 新增「前瞻专家调度（LES）」：模型设置里的新开关，仅 Qwen3.5 MoE 架构（如 MiniCPM-V 4.7 35B-A3B）显示。默认跟随「专家按需加载」：按需加载开启时自动启用。
- LES 预读下一层可能用到的专家、缓存常用专家，减少按需加载时的卡顿；直接读原 GGUF，不额外占用存储。
- LES 开启时模型在 CPU 上运行（GPU 设置对该模型暂不生效），「实际后端」如实显示 CPU。
- 下载源改为一处设置：设置 › 模型与后端 › 下载源，模型、语音、嵌入模型等所有下载共用；移除模型与加载、语音页、下载模型页顶部的单独切换。
- 修复 Three.js 等网页预览偶尔空白：等预览区域有了尺寸再加载，并在尺寸变化时通知页面重新布局。
- 原生库加入 LES 移植（来自 OpenBMB llama.cpp-omni，MIT），并修正上游 prefill 末层可能读错专家的问题。

## 2.5.3
**本版未在真机测试。**

- 新手引导改为聚光灯式界面导览：遮罩挖空高亮当前按钮，提示卡片显示说明与步骤数（如 3/22），可跳过 / 上一步 / 下一步 / 完成。
- 导览先逐个介绍首页按钮（侧边栏、模型、角色、新对话、输入框、智能体、技能、附件、思考、速度、语音键、侧边栏快捷入口）。
- 导览随后自动进入模型页（下载、导入、单模型后端 / MTP / MoE）和设置（温度、速度档位、语音、知识库、智能体、MCP）。
- 导览期间只有高亮的按钮可点，遮罩和提示卡片拦截其他所有触摸；系统返回键回到上一步。
- 导览目标不在屏幕上时自动跳过，不会卡住；高亮框在目标之间平滑移动。
- 导览使用新的完成标记，看过 2.5.2 五页引导的用户也会看到一次；设置 › 关于与调试 › 新手引导 可重看。
- 移除 2.5.2 的五页引导页面及其文案。
- 设置 › 性能：后台运行权限行、温度限速与终止温度滑块改为展开 / 收起动画，不再突然出现。
- 设置 › 外观：自定义背景的模糊、遮罩、移除三行改为展开 / 收起动画。
- 设置 › 语音：系统朗读设置行、音色选择行随朗读引擎切换展开 / 收起。
- 回收站、生图历史、下载模型列表、技能选择列表的增删与筛选加入淡入淡出和位移动画。
- 角色卡编辑页改为与其他页面相同的推入 / 返回动画（原先直接切换）。
- 图片查看、网页预览全屏、生图历史大图打开时淡入并轻微放大，不再突然弹出。
- 设置 › 语音与翻译、外观、生成：灰色说明精简为一行或删除；语音模型行只留「音色 · 特点」，不再显示许可标注和「点按切换」。
- 设置 › 生成：参数说明改为调高 / 调低的效果（如温度「高更发散，低更稳定」），去掉「（GGUF）」后缀。
- 界面风格「柔光」更名「简约」（实心卡片）；「经典」为 2.4 毛玻璃样式。

## 2.5.2
**本版未在真机测试。**

- MCP 不再限制 20 个工具：已启用的工具全部提供给模型。
- MCP 服务页去掉「超出上限」红字提示。
- 知识库嵌入模型新增 Q4：Qwen3-Embedding-0.6B Q4_K_M、EmbeddingGemma 2 Q4_K_XL，更省内存。
- 嵌入模型标题标明 Q8 / Q4；默认仍为 Qwen3-Embedding-0.6B Q8。
- 嵌入器：末尾取向量（LAST）时，分词后缺少结束符会自动补上，截断时保留。
- 嵌入器：qwen3 模型未声明取向量方式时，按末尾取向量（LAST）处理。
- 新增新手引导（5 页）：首次启动显示一次，设置 › 关于与调试 › 新手引导 可重看。
- 网页读取优先正文（article/main），去掉导航、页脚、侧栏、Cookie 横幅、分享栏和重复段落。
- 网页按 Content-Type / meta charset 解码，GBK 等非 UTF-8 页面不再乱码；HTML 实体完整解码。
- 搜索结果解包 DuckDuckGo、必应、谷歌跳转链接，丢弃广告链接；摘要与截断不再切断半个字。
- 生图种子留空时每次都随机，生成后不再把种子写回输入框；本次种子显示在结果下方，可一键固定。
- 模型下载与导入使用同一存储位置：工作区位置在「下载」时，导入的模型也存到 下载/IRIDIS/models，不再落到 Android/data。
- MoE 专家按需加载：自动模式在内存「偏紧」时也会开启（之前只在「不足」时开，偏紧时可能直接崩溃）。
- 网页预览全屏：转屏后窗口不再超出屏幕（右侧按钮、底部内容被切掉）。
- 网页预览：脚本出错、脚本加载失败、WebGL 不可用时，在预览底部显示报错，不再静默空白。

## 2.5.1
**本版未在真机测试。**

**MoE / 模型**
- 新增「专家按需加载（MoE）」：MoE 模型的专家留在 CPU、从存储按需读取，省内存但较慢。
- 默认自动：MoE 模型且加载前内存检查不够时开启；可在模型设置里手动开关。
- 开启后加载不预读整个文件；内存检查按非专家部分 + 专家 25% + KV 估算。
- 新增「激活专家数」（MoE 模型，0 = 模型默认，最多 32）：越少越快，质量可能下降。
- 下载 › 推荐 新增 Gemma 4 19B REAP（IQ3_XXS / Q4_0，带识图投影）：第三方剪枝，中文未测，建议开专家按需加载。
- 按机型推荐：12 GB 内存额外推荐 IQ3_XXS，16 GB 及以上额外推荐 Q4_0（原推荐不变）。
- 隐藏 Stable Diffusion 1.5 (CPU)：不再出现在下载、生图选择和智能体生图里；已下载的可在 存储 页删除。
- llama.cpp 补丁：新增 llama_set_mmap_prefetch（见 native-patches/）。

**知识库**
- 每轮最多引用 2 段，只留和最佳结果分数接近的段（≥ 0.6 倍），门槛提高。
- 不再把命中段的前后文拼进来；追问不再带上一轮的关键词。
- 回复下的引用只算实际放进提示词的段。
- 语义检索：下载嵌入模型后，关键词 + 向量混合检索（RRF 融合，余弦门槛）。
- 下载模型新增「知识库嵌入模型」：Qwen3-Embedding-0.6B（默认）、EmbeddingGemma 2（省内存）；不进聊天模型列表。
- 添加文档后在后台生成向量，可停止；失败或没有嵌入模型时只用关键词检索。
- 知识库页新增一行，选择或查看嵌入模型。

## 2.5.0（2026-11-12）
相对 2.4.6 的最终变化。设置的结构、分类和位置与 2.4.6 相同。**本版未在真机完整测试。**

**两个包**
- `IRIDIS-2.5.0.apk`（普通版）：只带 libiris_llama.so，需 CPU 支持 i8mm（骁龙 8 Gen 1 及以后等）。
- `IRIDIS-2.5.0-legacy.apk`（老芯片兼容版）：多带 libiris_llama_compat.so（无 i8mm），给骁龙 855/865/870/888 等用，安装包大约多 13 MB。
- 两个包版本号、签名相同，可直接覆盖安装另一个。
- 普通版装在无 i8mm 的手机上：加载 GGUF 模型时提示「本机需安装老芯片兼容版」，不崩溃（7 种语言）。

**界面**
- 新界面风格「柔光」（默认）：中性灰底 + 实心卡片，无渐变、无模糊，设置图标单色。
- 5 套配色在柔光下只决定强调色。原样式保留为「经典」，在 外观 › 界面风格 切换。
- 统一字号、间距、圆角规范；各页背景统一。
- MCP 服务、知识库编辑、记忆列表、知识库、许可证 改为独立子页，有切换动画和预测性返回。
- 记忆列表、MCP、知识库编辑页的边距对齐；记忆/知识库/用量卡片字号与其它设置行一致。
- 智能体工具：读取文件、写入文件、本地搜索合成一行开关。
- 长期记忆开关移到 上下文、记忆和知识库 ›「记忆」卡片。
- 「模型与加载」页灰色说明精简。
- Android 16 实况通知：显示状态、模型名和字数、计时、停止按钮；能否进超级岛由系统决定。

**模型与速度**
- GGUF 新增无 i8mm 兼容引擎（老芯片兼容版包内）。
- MTP 加速（实验，默认关）：GGUF 自带 MTP 层的模型可用，CPU 和 GPU（GPU 为实验）。
- MTP 出错自动改回普通解码，不中断回复。
- Gemma 4（LiteRT-LM）也能开 MTP；旧版模型文件会提示重新下载。
- 模型列表显示「MTP」标签。
- 骁龙 8 Elite Gen 5 支持 NPU 生图（HTP v81，专用包）。
- 加载模型前检查内存，明显不够时提醒，可仍要加载。
- 下载 › 推荐 顶部按本机内存和芯片推荐一个模型。
- 两个 GGUF 原生库改为本地 clang 19 + NDK r27c 编译。

**功能**
- 知识库支持 .epub（单个上限 32 MB）。
- 智能体手机工具新增：手电筒、音量、响铃模式、屏幕亮度、打开系统设置页、电池电量。
- 备份与日志 新增「导出完整日志」（zip，不含 API Key）。
- 编译 compileSdk 36；新增权限 POST_PROMOTED_NOTIFICATIONS、WRITE_SETTINGS、ACCESS_NOTIFICATION_POLICY。

**修复**
- 大模型下载到 30–50% 失败：有进展就同源续传，不再轻易换源/放弃。
- 存储空间把生图模型当成未完成文件，误删风险。
- 克隆音色与内置音色同时选中、选了不生效。
- 骁龙 8 Elite Gen 5 生图被判不支持 NPU。
- 柔光风格下滚动时顶栏标题与内容重叠透字。

**移除**
- 「无障碍保活」（含 Shizuku 授权、开机自动重开）；移除 Shizuku 依赖和开机广播权限。
- 智能体工具列表不再显示内部工具「载入工具」。

## 2.5.0 Beta10（2026-11-11，测试版，未在真机测试）
**本版改动**
- MTP 加速（实验）现在也能在 GPU 上用（GGUF 模型，OpenCL / Vulkan）。NPU 和崩溃后的安全模式仍然不用。
- GPU 上 MTP 是实验功能：开关说明里会提示「GPU 上为实验，可能更慢或自动关闭」；说明里去掉了「仅 CPU」。
- MTP 生成中出错（草拟、校验、回滚等任一步）不再让回复失败：本次加载自动改回普通解码继续输出，原因写进日志。初始化失败也照旧退回普通解码。
- Gemma 4（LiteRT-LM，.litertlm）也能用 MTP：同一个「MTP 加速（实验）」开关，LiteRT-LM 模型都会显示，默认关，改后需重新加载。
- LiteRT-LM 开了 MTP 但模型文件是旧版（不含 MTP）或初始化失败：自动关掉 MTP 重新加载走普通解码，并提示「此模型文件不含 MTP，需重新下载新版」。
- 「MTP」标签：LiteRT-LM 只在 Gemma 4 E2B / E4B 的 .litertlm 文件上显示（按文件名判断）。
- Android 16 实况通知：去掉右侧重复的大图标；去掉在 HyperOS 上像卡在 0% 的进度条，改回普通文字（「模型名 · N 字」）。标题、计时、停止按钮、状态栏小字不变。
- 「模型与加载」页灰色说明精简：下载源说明改成一行「自动会测速并失败换源」；默认后端每组下的说明删除；底部「加载失败会自动回退…」删除；预加载、KV 缓存量化、识图用 GPU、空列表提示的说明压成一行。7 种语言同步。
- 修复：柔光风格下页面往上滚时，顶栏标题和下面内容重叠透字。顶栏现在是实心底色（经典风格不变）。
- 两个 GGUF 原生库（正式版、兼容版）重新编译，编译参数与 Beta9 相同。

**没做 / 跳过**
- 设置里其它页面的灰色说明本版没有逐页精简，只改了「模型与加载」页。
- 「下载模型」页的推荐卡片上，LiteRT-LM 模型不显示「MTP」标签（只在「模型与加载」的已安装列表显示）。
- LiteRT-LM 拿不到草稿数，MTP 统计保持 0，速度算法不变。
- 旧版 Gemma 4 文件如果开 MTP 也能正常初始化，App 无法察觉，就按普通速度运行，不会提示。
- 官方说明：Gemma 4 E2B 在 CPU 上开 MTP 可能反而更慢。
- 外挂草稿模型（Gemma 4 -assistant）仍未做。
- litertlm-android 依赖未升级（仍为 0.18.0，已满足 ≥0.11）。
- 应用内没有更新日志页面，所以只更新了本文件。
- 以上均未在真机测试。

## 2.5.0 Beta9（2026-11-11，测试版，未在真机测试）
- GGUF（llama.cpp）新增 MTP 投机解码（实验）：模型自带 MTP / NextN 层（GGUF 头 `<arch>.nextn_predict_layers` > 0，如 Qwen3-Next MTP、GLM-4.5 MoE、DeepSeek 系列 MTP 版）时，模型设置 › 性能 出现开关「MTP 加速（实验）」，默认关；打开并重新加载后，每步用模型自己的 MTP 层草拟最多 3 个 token，再由主模型一次校验，只保留与主模型采样一致的部分，输出与普通解码同分布。仅 CPU 后端（GPU/NPU 或崩溃后的安全模式自动不用）。不改 llama.cpp 版本（仍为 bee2332），JNI 链接 llama.cpp common（speculative / draft-mtp）。
- MTP 初始化任一步失败（模型无 MTP 层、内存不能回退被拒草稿、MTP 上下文创建失败等）都自动回退普通解码，不中断加载与对话，原因写入日志（IrisResource「MTP fallback: …」）。识图回复、上下文平移后本轮会话改用普通解码，直到缓存清空。
- 模型列表与「推荐」卡片在检测到 MTP 层时显示「MTP」标签（读取已下载文件的 GGUF 头，后台线程）。
- 统计：生成速度仍为「输出 token 数 / 生成耗时」，MTP 时只计实际输出的 token（被接受的草稿 + 校验产生的 token，被拒草稿不计）；每次回复的草稿数、接受数与接受率写入日志，消息页速度显示不变。
- 外挂草稿模型（Gemma 4 `-assistant`）本版未做。
- 修复：设置 › 存储空间 把已下载的生图模型（models/imagegen）列为「未完成的导入与其他文件 › imagegen · 无法识别」并提供「删除」，误点会删掉全部生图模型。现在 imagegen 文件夹（应用内与 Download/IRIDIS 两处）不再算未完成文件，模型分类下单独显示一行「生图模型」（大小），点进「生图」页管理和删除，存储页不提供整目录删除。
- Android 16 实况通知 / 超级岛（≤Android 15 不变）：标题改为状态「思考中」/「生成中」；正文「模型名 · N 字」（有速度时「模型名 · X tok/s」，取不到模型名就省略）；使用 Android 16 Notification.ProgressStyle 不确定进度，失败时退回 BigText（内容同正文）；大图标改为中性深灰圆底上的单色 IRIDIS 标志（不再显示启动器图标）；状态栏胶囊缩短为「思考」/「N字」；保留「停止」按钮，不着色、无自定义视图、渠道重要性不变。
- 两个 GGUF 原生库（libiris_llama.so 正式版、libiris_llama_compat.so 兼容版）均用本地 Debian clang 19 + NDK r27c sysroot 重新编译（正式版此前由 CI 的 NDK clang 18 编译，编译器不同，需真机确认）。
- 以上均未在真机测试。

## 2.5.0 Beta8（2026-11-10，测试版，未在真机测试）
- 修复骁龙 8 Elite Gen 5（SM8850，Hexagon HTP v81）生图被判「此芯片不支持 NPU 生图，已跳过 QNN 探测」：生图芯片表补上 SM8850→v81。8 Elite Gen 5 上 NPU 生图模型（sdq：FLUX.2 Klein / Z-Image NPU）恢复显示并使用 v81 库；QNN 运行库按 v81 安装（QNN 2.50 含 libQnnHtpV81Stub/Skel）。
- 8 Elite Gen 5 的 Stable Diffusion 1.5（NPU）与 Anything V5 文本编码器改用高通 AI Hub 的 8 Elite Gen 5 专用包（snapdragon_8_elite_gen5_for_galaxy，v0.64.0）；其他芯片不变。Anything V5 的 UNet/VAE 仍为 Local Dream 的通用包。此前在 8 Elite Gen 5 上下载过的 SD1.5（NPU，8 Elite 包）文件大小不符，需重新下载。均需真机确认。
- GGUF 引擎新增无 i8mm 兼容版（libiris_llama_compat.so，armv8.2-a+dotprod+fp16，不含 KleidiAI）：CPU 无 i8mm 但有 dotprod+fp16 的设备（骁龙 855/865/870/888 等）自动加载兼容版，有 i8mm 仍用原版；两者都缺时提示「需骁龙 855/865 及以上」（7 种语言）。stable-diffusion.cpp（CPU/NPU）与 Hexagon 版 llama.cpp 仍要求 i8mm，判断不变。兼容版在本地用 Debian clang 19 + NDK r27c sysroot 交叉编译（正式版为 NDK r27c 的 clang 18），速度低于原版，需真机确认。
- 修复大模型下载到 30–50% 前台失败：此前每个下载源只试 2 次，不论已下载多少，20 秒没有数据即算一次失败，手机网络卡两次整个下载就失败。现在某次失败前 .part 文件有增长就重置该源的尝试计数、同源断点续传；连续 2 次无进展才换源（与原来一致），每源最多 20 次失败；重试等待 1.5 秒起递增，最长 30 秒。文件大小不符 / 404 仍立即换源。
- 以上均未在真机测试。

## 2.5.0 Beta7（2026-11-10，测试版，未在真机测试）
- 智能体「手机操作」工具（phone）新增：手电筒（flashlight：on/off/toggle，后置闪光灯，无需相机权限）；音量（volume：查询/设置媒体、铃声、闹钟音量，百分比）与响铃模式（ringer：静音/震动/响铃，没有勿扰权限时说明原因并打开「勿扰权限」页，不崩溃）；屏幕亮度（brightness：查询/设置，没有「修改系统设置」权限时说明并打开该授权页）；打开系统设置页（settings：Wi-Fi、蓝牙、定位、飞行模式、显示、电池、应用详情；Android 10+ 应用不能直接开关 Wi-Fi/蓝牙，由用户在页面上点）；电池电量与是否充电（battery）。清单新增 WRITE_SETTINGS（需用户手动授权）、ACCESS_NOTIFICATION_POLICY。
- 设置 › 存储空间 › 备份与日志 新增「导出完整日志」（同组一行，设置结构不变）：导出 zip，包含运行日志 + 全部对话（或仅最近一次对话）的全文：用户消息、助手回复、思考内容、每次工具调用的名称/参数/结果/输出、时间戳、模型名与生成统计，以及导出时已加载模型的后端。每条消息的后端、每次工具调用的单独时间未被保存，无法导出（文件头已注明）；不写入 API Key，文本中疑似密钥的字符串会被打码。
- 以上均未在真机测试。

## 2.5.0 Beta6（2026-11-10，测试版，未在真机测试）
- 修复：智能体 › MCP 服务、知识库 › 新建文字/编辑文字 进入时没有页面切换动画（原来在当前页原地替换显示），改为与其它设置子页相同的推入/返回动画和预测性返回手势；从编辑页返回后知识库仍停在原来的文件夹。
- MCP 服务页、知识库编辑页的按钮与提示文字左右边距对齐其它子页（按钮对齐卡片边，提示文字对齐卡片内文字）。
- 修复：设置 › 关于 › 许可证、单个许可证全文 原地显示、无切换动画，系统返回手势处理不一致；改为独立子页（推入/返回动画 + 预测性返回）。
- 知识库支持 .epub 电子书：导入后按目录（OPF spine）顺序提取各章正文转为纯文本，照常约 500 字分块 + 关键词检索（BM25），只把命中的片段放进对话，不会整本塞进上下文；epub 单个文件上限 32 MB（其它格式仍 4 MB）。不加向量模型。
- 加载模型前内存预检：在模型管理、对话页切换模型时，先估算「模型文件 + 视觉投影 + 上下文」所需内存并与当前可用内存比较，明显不足时弹窗「内存可能不足」，可「仍要加载」或取消（不硬拦）。加载前读取 GGUF 文件头、视觉投影文件等改在后台线程，避免主线程卡顿（ANR）。
- 下载模型 › 推荐 顶部新增「为本机推荐」：按本机总内存与芯片档次（骁龙 / 天玑 等旗舰、中端、入门）推荐一个合适规模的对话模型（Qwen3.5 0.8B / 2B / 4B / 9B），并注明依据。
- 设置结构/分类/位置不变（同 2.4.6）。以上均未在真机测试。

## 2.5.0 Beta5（2026-11-09，测试版，未在真机测试）
- 智能体 › 工具：「读取文件」「写入文件」「本地搜索」合为一行「读写文件与本地搜索」，一个开关同时开关三者；权限「允许/拒绝」作用于三者，「询问」= 写入前询问、读取与搜索直接允许。三个工具各自的开关/权限仍分别保存，旧备份照常导入。工具列表合为一组（原来每类标题下只有一行），不再列出内部工具「载入工具」；工作区「文件」行不再重复显示路径。
- 长期记忆开关从 智能体 › 工具 移到 上下文、记忆和知识库 ›「记忆」卡片（关闭后不再注入记忆，智能体也不能用「长期记忆」工具）。
- 删除「无障碍保活」（设置入口、Shizuku 一键授权、开机/更新后自动重开、断开后自动重开），移除 Shizuku 依赖与开机广播权限。GUI 智能体任务开始前「已用 adb 授权时自动打开无障碍」（2.1.9）保留。
- 修复：上下文、记忆和知识库 › 记忆列表 / 知识库 进入时没有页面切换动画（改为与其它设置子页相同的推入/返回动画和返回手势）；记忆列表的搜索框、筛选、添加按钮贴屏幕边、与卡片错位；记忆/知识库/用量卡片的标题字号与内边距和其它设置行不一致。
- 修复克隆音色选择：选内置音色后仍用克隆音色朗读（两个都显示选中）；已删除的克隆音色仍让导入模型/内置音色显示未选中；朗读引擎为「系统 TTS」时选克隆音色朗读仍用系统声音（现在选任何本机音色会把朗读引擎切回「本机模型」）。

## 2.5.0 Beta4（2026-11-09，测试版，未在真机测试）
- 设置结构全部恢复 2.4.6，仅保留视觉改动。
- 恢复：设置首页的入口与分组、关于 › 开发者选项入口、各设置子页（生成、智能体、GUI 智能体、记忆与上下文、语音、API、外观、存储空间）的分类与项顺序、所有「高级」折叠、模型配置弹窗的原上下文/长度位置；被合并的项（MCP、纯色背景/动态混色、语音模型导入三行、清除 API Key、长期记忆开关等）拆回原样；Beta1–3 删掉的入口全部回来。
- 移除：首页「当前模型」重点卡、首页三组入口与常驻「开发者」卡片、存储空间标签页、模型配置「加载预设」、生成「回答风格」与「过热保护」三档入口、NPU 加速子页与开发者分组子页（相关设置字段保留默认值，不影响行为）。
- 分段选择控件整份恢复 2.4.6（Beta2/3 的新样式在真机上选中块错位、长文字被截断）；外观 ›「界面风格」改为 2.4.6 已有的单选两行。
- 保留：设计规范（字号/间距/圆角）、Beta2 克制配色（中性实心卡、单一强调色、单色图标、无渐变/模糊、0.5dp 描边）、统一页面背景、外观 ›「界面风格 柔光/经典」（放在外观页主题分组第一行）；深色返回手势背景修复、Android 16 实况通知、compileSdk 36。

## 2.5.0 Beta3（2026-11-09，测试版，未在真机测试）
- 设置砍减（按 v2 方案，功能能力一个不删）：去掉全部「高级」折叠（首页、加载选项、采样、性能、智能体模式、智能体大折叠、语音、外观；GUI 智能体的「自检与试运行」折叠也拆开）。每页直接露出 ≤6 项，其余放进可点进去的二级子页。
- 设置首页：当前模型卡（新增「重新加载」）+「模型」（模型与加载 / 生成 / 上下文、记忆和知识库）「能力」（智能体 / 语音与翻译 / API 服务）「系统」（外观 / 耗电与后台 / 存储空间）三组各 3 个入口 + 底部「关于 IRIDIS」和常驻「开发者」卡片（不再需要从关于页进入）。
- 「开发者」卡片 5 组：采样（温度、Top-P/K、Min-P、惩罚、种子）、上下文与记忆、后端与加载（默认后端、线程、Flash Attention、KV 缓存、批大小、mmap、预热、识图用 GPU、资源档配置）、温度阈值（限速/终止温度）、诊断与工具（资源诊断、速度测试、性能浮窗、运行状态机架）。
- 新的普通入口：生成 ›「回答风格」精确 / 均衡 / 创意（temperature 0.3 / 0.7 / 1.0，top_p 0.9 / 0.95 / 0.98，其余采样项为默认；数值为常见稳妥值，**待实测**）；耗电与后台 ›「过热保护」关 / 限速（42°C）/ 限速并停止（42°C 降速、48°C 停止）。开发者页的值改成非预设值时，对应普通入口显示「开发者自定义」并提供「恢复默认」；上下文页的「自动压缩」在开发者改了超出策略时同样显示。
- 「性能与资源」改名「耗电与后台」；资源档滑块移到「模型与加载」；打开「切到后台继续生成」时直接申请后台运行权限，未授权时才显示提示行。NPU 运行库与 GenieX 移到 模型与加载 ›「NPU 加速」子页（仅支持的芯片显示）。
- 去掉的重复/失效项：首页的语言、删除全部对话（外观 › 语言、存储空间 › 删除全部聊天记录 各留一处）；开发者上下文页的记忆列表、聊天时提议记住、自动压缩；性能页的性能浮窗；语音页的下载源；存储「位置」里的「模型与加载」跳转；QAIRT 默认后端（只有 NPU 可选）；上下文页「高级设置在开发者选项」提示；工具列表里的「载入工具」（内部工具）；开发者「顶栏按钮底色」。对应设置字段都留在 AppSettings 里，旧备份导入不受影响。
- 低使用率功能合并：MCP 服务并入 智能体 › 工具与权限；纯色背景与动态混色合为一行「背景底色」（默认/纯色/动态混色）；导入语音合成模型的 3 行合为一行「导入…」；历史检索索引与记忆注入预算合为一行只读状态；清除 API Key 改为 Key 行上的按钮；长期记忆总开关与清空记忆移到「记忆」列表页顶部。
- 子页：智能体 › 运行方式 / 工作区 / 工具与权限（› 联网搜索〔搜索服务 + 浏览器〕/ 操控手机〔› 保活〕/ 技能 / MCP）；语音 › 朗读设置 / 语音识别 / 翻译；外观 › 背景 / 显示与反馈；存储空间改为「占用 / 清理与备份」两页。
- 主页（聊天界面）布局与 Beta2 克制配色不变。

## 2.5.0 Beta2（2026-11-09，测试版，未在真机测试）
- 「柔光」改为克制配色（反馈：Beta 花哨、廉价）：去掉页面背景渐变和首页彩色光晕；浅色为 #F5F5F7 灰底 + #FFFFFF 白卡，深色为 #111214 深灰底 + #1C1D20 卡片（中性灰，不再偏蓝紫）。卡片、浮动按钮、输入框、弹窗/抽屉全部改为不透明实心，不再模糊，去掉高光和厚描边，只留 0.5dp 低对比分隔线（浅色仅极弱阴影，深色无阴影）。
- 设置图标去掉彩色底块，改为单色灰；分组标题改为次要灰色小字；设置首页「当前模型」卡改为与其它卡相同的中性卡，只用字重区分模型名与状态，「切换模型」为强调色文字链接。分段选择为中性灰底 + 白色选中块（深色为浅一档灰），选中文字用正文色。
- 5 套配色仍保留，在柔光下只决定强调色（开关、选中态、主按钮、链接）。经典风格不变；主页布局不变。

## 2.5.0 Beta（2026-11-08，测试版，未在真机测试）
- 新面貌「柔光」（默认）：浅色为柔和的渐变底，深色改为深灰蓝（不再纯黑）；设置首页顶部新增彩色「当前模型」重点卡（模型名、加载状态、切换模型）；设置图标加主题色圆角底块；分组标题用主题色。原样式保留为「经典」，在 设置 › 外观 › 界面风格 切换。默认/樱花/薄荷/丁香/奶油 5 套配色在两种风格下都可用。
- 设置减负（功能一个不删，只是重新分层）：设置首页 7 个入口（模型与加载、生成、智能体、记忆与上下文、语音、外观、存储空间）；性能与资源、API 服务、语言、关于 IRIDIS、删除全部对话 收进首页底部「高级」。外观页只露出风格/深浅色/配色/视觉效果/语言，背景、触感与提示音、网页渲染收进「高级」。存储空间拆为「概览 / 清理 / 位置」三页。模型配置弹窗新增「加载预设」（默认/省内存/均衡/长上下文，一键设置上下文长度与 KV 缓存），上下文与长度、采样、性能、缓存都折叠在「高级」里。下载源在柔光风格下改为分段选择。
- 设置子页收纳：生成页露出 系统提示词/深度思考/思考预算/最大生成长度/温度，其余采样项在「高级」；智能体页露出 智能体模式/最大步数/工作区，工具与权限、MCP、内置浏览器、GUI 智能体、搜索/技能/备份收进「高级」；语音页露出 朗读引擎/语速/试听/自动朗读/识别语言/语音模型包，导入音色、克隆音色、翻译收进「高级」；API 页本就 ≤6 项，不变。
- 聊天顶栏（柔光）只保留 菜单 / 模型 / 新对话 三个按钮，「角色」移到模型菜单里；经典风格保持原样。聊天页、欢迎页和各设置页共用同一套背景骨架。
- 统一设计规范：字号 5 级（28/20/16/14/12）、间距 4/8/12/16/24、圆角 12/20/28，集中在主题里定义，界面代码中写死的字号/间距/圆角已替换为规范值（细节像素可能与 2.4.6 有轻微差别）。
- Android 16 实况通知（Live Updates）：后台「生成中」通知在 Android 16 上改为可提升的实况通知——标题为会话名，正文「正在思考…/生成中 · N 字」，带计时器和状态栏短文字；澎湃 OS 3 等系统可显示在超级岛/状态栏胶囊（是否显示由系统决定）。Android 15 及以下保持原通知。未使用小米私有接口。
- 构建：compileSdk 36（targetSdk 仍为 35）；新增权限 POST_PROMOTED_NOTIFICATIONS。

## 2.4.6
- 修复：App 设为深色而系统为浅色时，返回手势预览背后露出白底。
- 生图改在独立进程运行：显存/内存不足或驱动崩溃只结束生图进程，对话、智能体、终端、本地 API 不受影响，生图页提示原因。
- 本地 API 非流式请求（stream:false）生成较慢时先回响应头并定时发空白保活，客户端不再报「Request timed out」反复重试。
- 修复：MCP 填本机/局域网 http:// 地址（如 http://127.0.0.1:8787/mcp）报「Cleartext HTTP traffic not permitted」连不上。现在允许明文 HTTP（填 http 时界面仍有不加密提示）。

## 2.4.5（2026-11-07）

- 修复旧模型挂载视觉投影无反应（Issue #12）：2.3.5 之前导入的模型直接放在 models/ 根目录。在「模型配置 › 视觉投影 › 从文件挂载…」选完文件回到应用时，「模型与加载」页会刷新并清理根目录里的临时 .part 文件，正在复制的 mmproj 被删掉，复制失败且错误被吞掉，所以没有任何反应；新下载/重新导入的模型在自己的文件夹里，不受影响。现在复制中的文件受保护，挂载时显示「正在复制视觉投影文件…」，失败会写明原因；放在根目录的旧模型，mmproj 会以「模型名-」开头保存，自动配对、随模型一起删除，也不会和别的模型的同名 mmproj-F16.gguf 混用（同名但大小不同时会替换而不是沿用）。
- 修复 write_file 写入被截断（Issue #11）：智能体每一轮最多生成 min(最大生成长度, 1536) 个 token（含思考），超出后工具参数被自动补全成合法 JSON，文件只写进前半段却显示成功；不同模型分词和思考长度不同，所以截断位置不一样。现在每轮上限随上下文窗口放大（窗口的 3/8，1536–8192；手动设得更低的仍按设置）；若仍被长度上限截断，只写入已完整收到的行，步骤卡显示「已写入前 N 行（回复达到长度上限被截断，等待续写）」，并告诉模型从哪一行之后用 append=true 继续追加；一行都不完整时不写入并提示分段写。
- 修复展开深度思考/工具调用日志时快速下滑导致上半屏文字错乱（Issue #10）：展开/收起动画在列表开始滚动时立即跳到最终状态，滚动期间工具步骤列表也不再做尺寸动画。
- 工具调用确认弹窗点空白处不再默认拒绝（Issue #9）：点空白或返回键会把弹窗收成右下角的「待确认：工具名」小胶囊，点它重新展开，由你选择允许或拒绝；智能体会一直等待。
- 点击会话中的图片查看大图（Issue #13）：自己发送的图片（以及输入框里待发送的图片）点开即全屏查看，可双指/双击缩放、拖动（不会拖出画面），一条消息有多张图时可左右切换，可保存到相册或分享。回复里的 Markdown 图片与步骤图片沿用同一查看器（黑底、缩放范围同样受限）。
- 新增「识图用 GPU」开关（设置 › 模型与加载，默认关）：关闭时与 2.4.4 相同，骁龙（Adreno）上视觉投影 mmproj 在 CPU 上运行；打开后与模型一起走 GPU，识图更快，但个别机型可能卡死。天玑等其他 GPU 不受影响。重新加载模型后生效。
- 新增导入语音合成模型（设置 › 语音 › 导入的语音合成模型）：支持 sherpa-onnx 格式，可选文件夹、选 .tar.bz2 压缩包或粘贴 https 下载链接；按文件自动识别类型：有 voices.bin 为 Kokoro，含声码器（vocos / hifigan）为 Matcha，一个 .onnx 加 lexicon.txt + tokens.txt 或 espeak-ng-data 为 VITS（Piper、MeloTTS 等）。导入后可设为朗读音色（多音色模型可在「音色编号」里换）、删除（删除前确认）。不支持 GPT-SoVITS、RVC；原版 Piper 模型（.onnx + .onnx.json）会提示先转换为 sherpa-onnx 格式。
- 天玑 9500：「下载模型」新增「Qwen3 0.6B（NPU）」（litert-community/Qwen3-0.6B 的 Qwen3-0.6B.mediatek.mt6993.litertlm，a16w8，4K 上下文，纯文字，Apache-2.0，1.20 GB；模型卡写 992 MB，实际文件 1,202,913,280 字节，以 HF API 为准），只在 MT6993 上显示。该文件不带 Jinja 模板，由 LiteRT-LM 按文件自带的对话标记拼接。未在天玑真机验证。

## 2.4.4（2026-11-07）

- 新增天玑 NPU（实验，Issue #6）：LiteRT-LM 的联发科 NeuroPilot 后端。天玑 9300 / 9400 / 9500（MT6989 / MT6991 / MT6993）在「下载模型」最前面会看到「Gemma 3 1B（NPU）」，即谷歌官方为该芯片编译的版本（q4，1K 上下文，纯文字，约 1.03 GB）；其他手机不显示。Hugging Face 上该仓库需同意 Gemma 条款，默认从魔搭下载（文件大小已与 HF 核对）。
- 联发科调度库 libLiteRtDispatch_MediaTek.so（Apache-2.0，330 KB，Google Maven litert-npu-runtime-mediatek 2.3.2）内置在安装包，加载时自动启用，无需下载、无需同意高通条款；NeuroPilot 驱动用手机自带的。设置 › 模型与加载 的 NPU 一栏在天玑手机上显示联发科状态。
- 天玑 7300 等其他天玑芯片目前没有官方 NPU 对话模型。本版未在天玑真机上验证：调度库不是与 litertlm 0.18.0 同批构建的；系统 NeuroPilot 驱动比模型旧时会初始化失败（LiteRT-LM #1268、Gallery #1230），失败时提示原因并附原生日志。
- 新增删除消息：长按自己的消息、或点 AI 回复下方「⋯」都有「删除」（确认后删除，只删这一条；生成中的回复不能删）。
- 新增下载通知：下载任何模型（对话、生图、语音、翻译）时通知栏显示进度、大小和百分比，完成或失败另有通知；下载期间以前台服务保活，切到后台不再中断。首次打开「下载模型」会请求通知权限（Android 13+）。
- 「模型与加载」页：「下载模型」改为大按钮，「导入模型文件」「导入文件夹」移到下方。
- 文案不再被「…」截断：模型的格式与大小、下载卡片的用途与进度、失败原因、设置项的值等改为换行显示完整；按钮、分段控件和顶栏模型/角色名改为先缩小字号再截断（例如顶栏不再显示「Spark …」）。
- 修复挂载 mmproj 后手机卡死：骁龙（Adreno）上视觉投影改在 CPU 运行（之前与模型一起放在 GPU，识图时可能让 GPU 卡住、连系统桌面一起冻结）；加载前的内存预检把 mmproj 也算进去，内存不够会提前提示。
- 修复 Spark X2.6 / X2.5 思考异常：llama.cpp 内置模板不认识 Spark 的对话格式，之前退回了 ChatML，模型把回答写进了思考区。现在按模型自带模板原生拼接（含思考开关）。

## 2.4.3（2026-11-06）

- 生图内存不足的提示缩短为一句。
- 生成历史页跟随应用语言（之前固定中文）。
- Qwen3.5 9B（MNN）显示的大小改按实际文件计算。
- 新增 NPU 生图（实验，仅骁龙 8 Elite 及以上 / Hexagon HTP v79+）：「Z-Image Turbo（NPU）」与「FLUX.2 Klein 4B（NPU）」。文本编码器、扩散模型、VAE 全部在 NPU 上跑，扩散模型用 FP8（E4M3）权重。引擎来自 stable-diffusion.cpp 的高通分支（leejet/stable-diffusion.cpp PR #1970，happyyzy，MIT，固定在 854c9d1），新原生库 libiris_sdq.so 与 HTP v79/v81 运行库随模型下载（GitHub 标签 sdqlib-854c9d1），逐个校验 SHA-256 后才加载；与对话引擎、GPU 版生图库互不冲突。参考数据（分支 README，骁龙 8 Elite，端到端）：Z-Image 1024² 8 步 82.53 秒，FLUX.2 Klein 1024² 4 步 37.38 秒；README 未注明内存。Z-Image 文本编码器换成 unsloth Qwen3-4B Q4_0（README 用另一份），未验证。本版尚未在真机上验证。
- 内存低于 15 GB 的手机，文本编码器算完提示词后即释放（te=disk），避免 6 GB 扩散模型和 2.4 GB 编码器同时常驻；16 GB 以下内存原作者未验证。
- NPU 生图过程中应用若被系统杀掉，下次会先提示，可点「重试 NPU」或改用 GPU 版模型。
- 非 8 Elite 的手机看不到这两个模型，原有 GPU/CPU 版不变。
- 生成历史管理：标题显示张数与占用空间；点开大图可左右翻、查看提示词/尺寸/步数/种子等参数，可「用这组参数」一键填回、复制提示词、保存、分享、发到对话、删除；长按或点「管理」多选，全选、批量删除（删除前确认，只删生成结果）。
- 修复：NPU 生图内存不足时误报为 GPU，并建议把 512 「调小」到 768。现在 NPU 有专用提示（权重占多少、调分辨率帮助不大），内存预检拦下时可点「仍然生成」跳过一次；GPU 提示去掉固定的 768×768 示例。
- 特色模型：加 Ternary Bonsai 2 9B（上游 Q2_0，2.56 GB，纯文字）。同仓库的 PQ2_0、PTQ1_0、MTP、DFlash 文件需 PrismML 分支，本应用不支持。
- 下载模型：每个 MNN 对话模型（Qwen3.5 0.8B/2B/4B/9B、三个 Opus 蒸馏版、Qwen3 0.6B/1.7B/4B/8B）旁边加了 GGUF 版（Q4_K_M，llama.cpp，可走 CPU/GPU），Qwen3.5 系列可勾选下载视觉模块。来源 lmstudio-community 与 Jackrong，魔搭有同名镜像（大小与 SHA-256 已核对）。Qwen3.5 9B GGUF 5.63 GB，比 MNN 版（7.27 GB）小。

## 2.4.2（2026-11-06）

- 生图进度不再「卡在 452/452」：sd.cpp 会在第一次生成时才加载文本编码器和扩散模型的权重（如 386、452 个张量），2.4.1 把这些加载计数也显示成「第 x/y 步」，加载完开始算第 1 步时看上去就像卡住。现在分开显示「加载模型权重 x/y」「第 1/8 步计算中（首步最慢，含 GPU 初始化）」「已完成 n/8 步」「解码图片」，并显示已用时间。超过 2 分钟或出错时可「复制生图日志」发给开发者。
- 生图 CPU 线程只用性能核：之前按核心数全开，小核拖慢每一步；现在与对话引擎同一规则（三簇 CPU 去掉最小簇，最多 8 线程）。
- 修复「终止温度」没到就停：之前系统一报 SEVERE、或预测 10 秒后的余量（headroom）一次 ≥1.0 就终止，跑大模型时澎湃 OS 等系统很容易短暂出现，于是电池才 4x°C 就停了，提示却写着电池温度。现在只在电池达到设定、系统报告 CRITICAL、或余量 ≥1.0 持续 20 秒（至少 3 次读数）时终止；提示写明是「电池 xx°C」还是「系统报告严重过热」。
- 修复终止后重新加载模型不再受保护：之前要降到设定以下 2°C 才重新生效，期间手动重载的模型再热也不会停。现在每次加载、生成、生图都会重新生效；仍高于终止温度时拒绝开始并提示先降温。
- 终止温度触发时也卸载离线翻译模型；若正好在处理长输入（MNN 预填充不可打断），提示「当前计算结束后完成卸载」。

## 2.4.1（2026-11-06）

- 修复 AI Hub（QAIRT）模型加载失败（Q 群反馈 Hy-MT2、qwen3-vl 报 “Model loading failed”）：GenieX 从 0.8.0 升级到 0.10.0（QAIRT 2.45 → 2.50，AI Hub 新包已用 2.50 编译）。加载前会读包里的 htp_backend_ext_config.json / metadata.json：芯片代际不符（如 8 Elite 的 V79 包放到 8 Elite Gen 5 上）或 QAIRT 版本高于 2.50 时直接给出中文原因；其余失败也提示「多为 QAIRT 版本或芯片不匹配」。已装旧运行库的手机会提示到 设置 › 模型与加载 重新下载（约 89 MB）。
- 修复 Z-Image / FLUX.2 用 GPU 生图时卡死、第 2 步闪退：文本编码器（Qwen3-4B，约 2.5 GB）改在 CPU 上跑，只有扩散模型和 VAE 上 GPU（之前 sd.cpp 按驱动报告的「显存」把全部权重塞进 Vulkan，手机共享内存被吃光）。生图前按可用内存估算，不够时提示调小分辨率或改用 CPU。生图页新增「改用 CPU」与「重试 GPU」（GPU 崩溃过一次后会自动改用 CPU，现在可以手动再试）。未改动原生库。
- 修复知识库「随便说点什么都引用」：检索去掉停用词和几乎每段都有的常见词，并要求命中至少 2 个不同关键词且覆盖问题的大部分（单个词需 ≥3 字或命中文件名），分数按问题归一化后再过门槛；「你好」「今天心情不错」「讲个笑话」这类闲聊不再检索到资料。回复下方的出处/「引用 n 段知识库」只在回复真的提到文件名或 [n] 时显示；注入提示改为「仅当资料直接回答问题时才引用，否则不提」。智能体 kb_search 用同一门槛。
- 代码精简（功能与界面不变）：删除约 1050 行无用代码（不再使用的成员、旧「档案模式」板块场、未接入的 Hexagon 生图分支、最近提示页、65 条未用文案×7 种语言）；three.min.js 不再打包，HTML 预览按需由 three.module.js 生成（两种引用方式照常可用，内容逐字节一致）；ChatViewModel（2275 行）与 ChatScreen（1506 行）按职责拆成同包多个文件，纯搬移。

## 2.4.0（2026-11-05）

- 生图：接入上游 stable-diffusion.cpp（MIT，固定在 3e92bf9），新原生库 libiris_sd.so（自带 ggml，仅导出 JNI 符号，不与对话引擎冲突）。
- 新模型（均 Apache-2.0，可在 生图 页直接下载）：FLUX.2 Klein 4B（Q4_0，4 步，约 5.3 GB）与 Z-Image Turbo（Q3_K，8 步，官方称擅长中英文字渲染，约 6 GB）。两者共用同一个 Qwen3-4B 文本编码器，第二个模型只多下约 3 GB；删除一个模型时共享文件保留，两个都删才清掉。
- 运行：GPU 走 Vulkan，失败自动改用 CPU；若 GPU 驱动让应用闪退，下次自动只用 CPU。生图前会先卸下对话模型，权重常驻到空闲超时后释放。尺寸 512–1024 可选，大于 512² 时 VAE 分块解码以省内存。
- 智能体 generate_image：仍优先用较轻的 SD1.5 模型（对话模型此时不卸载）；只装了新模型时才用它们；带参考图时不会选到新模型。
- 暂不支持：这两个模型的以图生图；骁龙 NPU（Hexagon）加速生图留待后续。CPU 路径与对话引擎一样需要 dotprod/i8mm（骁龙 8 Gen 1、天玑 9000 及以后）。
- 智能体看屏更快更省电：离线 OCR 只重新识别和上一张截图相比变了的区域，画面没变就直接复用上次结果。
- 修复切换模型「没反应」：已加载 MNN 模型（如 Qwen3.5 2B）时点另一个模型，旧模型要等正在跑的预热/预填充结束才能卸载，期间界面毫无变化。现在点下立即显示新模型「加载中」，并提示正在等上一个任务停下；预热会先取消。后台对话在生成时点模型也会给出提示，不再静默忽略。
- 安装包不变大：生图引擎 libiris_sd.so（约 64 MB）不放进 APK，下载 FLUX.2 / Z-Image 时一并下载（GitHub 标签 sdlib-3e92bf9），校验 SHA-256 后才加载。
- 自检的 4.5 GB 可用内存门槛为估计值。
- MOSS-Image：上游已支持，但 5B DiT + Qwen3.5-9B 编码器在手机上过重，且社区 Turbo 合并版许可未核实，本版不上架。

## 2.3.6（2026-11-05）

- 引擎：llama.cpp 升级到 b12099（bee2332），内置 Hexagon 运行库同步到 b12099。上游此区间含 Gemma 4 预填充、Adreno OpenCL IQ4_XS 与 Hexagon 采样等优化（上游说明，IRIDIS 尚未实测速度）。
- GPU：非骁龙机型（天玑、Exynos、Tensor 等 Mali / Immortalis / Xclipse GPU）的 GGUF 可走 Vulkan；骁龙仍走 Adreno OpenCL。上次加载闪退进入安全模式时，Vulkan 也一并关闭。
- 对话页：空白首页加「快捷工具」——写作、翻译、总结、润色、解释代码、防诈检测，点一下预填指令，补上内容再发送。

## 2.3.5（2026-11-04）

- 顶栏：「模型」「角色」两个胶囊用同一套展开动画（胶囊变成面板顶栏）；模型面板收窄到 236dp，列表行高 40dp、超过 5 个才滑动；角色面板贴内容宽度，展开时胶囊隐藏，不再漏出描边角。
- 对话页：顶部的轻微混色在对话中也保留（以前只在空白首页）。
- 模型：导入文件夹支持 GGUF 主模型 + mmproj 视觉投影并自动关联；单个 GGUF 可在导入后或模型配置中挂载/替换/移除 mmproj（#8）；GGUF 改为每个模型一个文件夹，旧的散放文件照常识别。「视觉」标签覆盖所有格式（GGUF+mmproj、LiteRT-LM Gemma 3n/4 等、带 visual.mnn 的 MNN、带视觉编码器的 QAIRT）。
- 模型与加载：去掉「资源档位」（输入框的速度按钮设置同一项）和「最近提示」入口。
- 下载模型：文件列表每行只显示档位、大小和内存提示，同档位多个文件时才显示区分名，Q4_K_M 高亮；去掉许可证行、点赞数和 GGUF 徽标。
- 角色编辑器：只留「名字」「设定」（直接写提示词）「开场白（可选）」；性格、场景、备选开场白、标签收进「高级」，导入的卡用到时自动展开。
- 技能：在「技能」里选了技能或工具会立即开启智能体；关闭智能体会一并移除已选的技能/工具。
- 修复：有历史对话时启动即闪退（聊天页初始化顺序导致的 NullPointerException）。
- 修复：使用角色时闪退（角色宏正则在 Android 上语法错误）。
- 本地 API 加固：未设 Key 时拒绝 `Origin: null` 和非回环 Host（防 DNS rebinding），无 Key 不发 CORS，防慢速连接占满并发，WakeLock 计数修复（#4，感谢 @Runa-Asahi）。

## 2.3.4（2026-11-04）

- 知识库：只有整条消息是确认词（好的/继续/ok…）才跳过检索；SAF 导入的文件删除时只移除引用，原文件不动，可恢复。
- 角色：离开绑定模型的角色对话时提示「换回原模型」（不自动切换）；智能体模式也应用世界书与历史后指令；顶栏角色面板按屏幕贴边、靠右时向左展开。
- 语音：设置里的试听始终使用全局音色。
- 设置：「语言」成为独立入口与页面（从外观移出）。
- 测试与文档：修复偶发失败的 v229 测试；开发包新增 docs/dev/roadmap/。

## 2.3.3（2026-11-04）

- 顶栏「角色」胶囊；智能体自定义工作区（Issue #7）；角色音色只作用于当前对话；知识库回收站（30 天）。

## 2.3.2（2026-11-04）

- 角色卡：新页面（侧边栏「角色」）。新建 / 编辑（头像、名字、描述、性格、场景、开场白与备选开场白、对话示例、系统提示词、历史后指令、标签、作者备注）；导入 SillyTavern V2/V3 的 PNG、JSON、CHARX，导出 PNG（同时写 ccv3 与 chara）和 JSON，未知字段原样保留。用角色开始对话：系统提示词按卡组装（支持 {{char}}/{{user}} 等宏），开场白作为第一条回复并可用 ‹ › 切换备选；可选绑定模型、朗读音色、生图风格（本机没有就保持当前）；头像显示在顶栏和回复上方。内置世界书 v1：关键词触发，预算约为上下文的 10%。
- Bonsai：Q1_0 / Q2_0 低比特 GGUF 只走 CPU / GPU；PrismML 专用 PQ2_0 / PTQ1_0 加载前给出提示（不再交给原生加载器）。推荐列表「特色模型」新增 Ternary Bonsai 2 2B / 4B（Q2_0，测试）。
- 知识库：注入预算（最近 2 轮、≤15% 上下文）、去重、追问判断、用量里单独显示；txt / md 可编辑；文件夹（最多 3 层）。
- 文档：README / 架构 / 构建 / 第三方声明更新到 2.3.2。

## 2.3.1（2026-11-04）

- 7 种界面语言：简体中文、繁體中文、English、日本語、Deutsch、Español、हिन्दी（切换后自动重启一次）。
- 存储空间页：查看占用，清理未完成的下载文件。
- 修复：暂停中的下载 .part 文件被误删。

## 2.3.0（2026-11-03）

- GUI 智能体（测试）借鉴 Mika 升级：滚动 / 滚动直到找到、长按与滑动时长、界面元素精简、OCR 兜底、屏幕诊断、无响应 / 崩溃处理、卡住恢复、步骤记忆、完成核对。
- MCP：可添加远程 MCP 服务，其工具供智能体调用。
- 本地翻译：消息可翻译，用当前模型或 Bergamot 离线包（中↔英）。

## 2.2.17（2026-11-03）

- HTML 预览内置 Three.js，可直接运行 3D 场景。
- GGUF 配 mmproj 可看图（llama.cpp mtmd）。
- 「下载模型」整页重做：推荐列表（对话 / 特色模型 / 生图 / 语音 / 翻译）、暂停与继续。
- 修复：自动整理估算计入记忆 / 知识块、按住说话手势、可回看最近提示、联网搜索引用变成上标链接、知识库粘贴文字。

## 2.2.13 – 2.2.16（2026-11-02）

- llama.cpp 升级到 785322d（Gemma 4、K2 Horizon、LFM3 等）；崩溃后安全模式、OpenCL 卡住检测并改用 CPU。
- GGUF 走 NPU：内置 llama.cpp Hexagon 运行库，GenieX 失败或未安装时使用（测试）。
- 加载前内存预检、模型写标题、历史回收站（30 天）、Token 上限「无限」、纯色背景、思考中不执行工具、GUI 停止立即生效、无障碍保活（Shizuku）。
- 下载源自动选择（魔搭 / hf-mirror / Hugging Face，测速、换源续传）、在线搜索 GGUF、「模型与加载」页合并档位与加载设置。

## 2.2.9 – 2.2.12（2026-11-01）

- 界面按新设计改版；GUI 智能体（测试）、文件管理（测试）。
- 记忆条目化（去重、冲突合并、「记住？」建议、记忆列表）；知识库按相关度注入并显示出处；上下文「整理」单开关。
- 动态混色背景、系统 TTS 朗读引擎、过热自动停止并卸载模型。
- 生图新增 Anything V5（动漫，NPU）。

## 2.2.5 – 2.2.8（2026-10-31 – 11-01）

- 顶栏与模型面板细化（玻璃浮层、展开动画、对称布局）、底部面板贴底不透明、按压反馈。
- 工具调用解析更宽松（GLM-4.5 等格式）、思考预填充流式输出、重试保留首次结果。

## 2.2.4（2026-10-31）

- 首页顶栏改为 Kimi 风格：左侧圆形悬浮菜单键 + 圆角模型胶囊（模型名 + 引擎/状态小字），右侧圆形新对话键；不再有整条顶栏，对话内容从下方滚过。
- 模型下拉改为紧凑圆角卡片（约 260dp，最高半屏可滚动，行高 44dp，右侧引擎标签、当前模型打勾），保留拖动排序；不再把 mmproj/视觉投影文件列成模型。
- 统一设计语言：设计令牌（间距 2–32、圆角 12/16/20/全圆、柔和阴影 IrisElevation、图表色），共享组件 IrisTopBar / IrisCard / IrisPill / FloatingIconButton / GlassSurface；所有二级页面改用悬浮圆形返回键 + 胶囊操作区，分组卡片 20dp 圆角，行更紧凑。
- 液态玻璃：Haze 1.2.2 背景模糊（Android 12+ 真模糊约 20dp，以下自动改为半透明底色），用于首页悬浮按钮与模型胶囊、模型菜单、侧边栏、二级页顶栏、对话框、底部弹层与菜单；细高光描边、柔和阴影、按下缩放 0.96。
- 终端插件取消：删除 :terminal-plugin 模块与 run_command 工具、插件检测、<queries> 与 RUN_COMMAND 权限，以及 PRoot/talloc/shmem 相关许可声明。
- 首页底部输入区与空状态未改动。

## 2.1.9（2026-10-23）

- 新增「文件」页：浏览 Download/IRIDIS、排序、打开/分享/重命名/删除/新建文件夹、文本与 Markdown 预览；系统文件夹固定置顶不可改删。
- 可选「卡片」视图：伪 3D 档案卡组（循环卡组、滚动数字、解密式详情），设计灵感 LBEILC/RhineLabUI，MIT。
- 文件页顶栏改为视图菜单（列表 / 卡片）；卡片视图修复空出上半屏、后方卡片文字透出与滑动时边缘卡片闪烁。
- 语音提速：智能体语音回答边生成边逐句朗读（工具调用轮不读）；语音提示固定放在系统提示末尾，多轮语音可复用 KV 缓存；外放回声保护尾巴 450→200ms、残留上限 1500→600ms，并保留关麦期间最后约 300ms 的预录音频，不再吞开头音节。
- 输入框两行改版已撤回，恢复 2.1.8 输入框。

## 2.1.8（2026-10-23）

- 语音：外放时半双工收音（朗读时关麦），并过滤识别到的自己朗读内容的回声文本。
- 修复发送后卡住：模型加载中立即显示回答气泡并可停止；90 秒无输出自动停止（看门狗）；模型预热 60 秒超时；修正「忙碌」状态判断。
- 搜索参数解析加固：支持单引号、无引号的值、数组形式的 query、内嵌引号。
- 生图：HTP 性能投票加速去噪；空闲 60 秒释放 NPU 计算图，离开生图页时释放。

## 2.1.7（2026-10-22）

- 修复：智能体用完工具后不给回答；模型加载中发的消息会等加载完再回答；加载可取消；点按空对话页图标加载「默认模型」。
- 生成中也能发送：「停 / 等等 / 不对…」打断并开始新一轮，其他内容作为补充排队。
- API：可自定义 API Key（支持 Bearer 和 x-api-key）。
- 语音对话可调用工具（先说「我查一下」，只读最终回答）；朗读去掉 Markdown、代码、链接、表情，最多 3 句；修复键盘打开时长按语音胶囊被取消。
- 新增「识图清晰度」：快速 384 / 标准 512（默认）/ 清晰 1024；非 MNN 引擎默认由 1024 降到 512，识图更快。
- 新增「生图」页与智能体工具 generate_image、生图模型下载、QNN NPU 生图引擎。

## 2.1.6（2026-10-21）

- 聊天富内容渲染：回答里的 html / svg 代码显示为可预览的卡片；Markdown 图片直接显示，点开全屏查看，可保存、分享；web_fetch 抓网页时一并带回图片；新增「渲染网页代码」「加载网络图片」两个开关。
- 输入框改版：右侧一个长条语音胶囊——点按 = 语音通话，长按 = 语音输入（上滑取消），有文字时变「发送」，生成中变「停止」；新增「技能」按钮，可为本条消息指定技能或工具；回形针改为「+」。
- 提示词精简与 KV 前缀复用：智能体系统提示约 780 → 570 token；计划和压缩摘要移出系统提示（计划跟在最新一条用户消息后，摘要放在历史最前），系统提示保持不变以复用缓存；知识库片段留在所属消息上，不再导致整段重新预填充；GGUF 新对话复用已有缓存。

## 2.1.5（2026-10-21）

- 修复：设了自定义背景后，底部手势条区域是一条不透明色带、顶栏把背景图截断；现在背景铺满全屏，顶栏半透明。
- 系统栏完全透明，不再有导航栏对比度遮罩；没设背景时小白条区域与对话页同色。

## 2.1.4（2026-10-21）

- 外观：新增 4 套配色——樱花粉、薄荷绿、丁香紫、奶油黄，均有浅色 / 深色两版；在「配色」色块里点选，默认配色不变。
- 外观：新增「自定义背景」，从相册选图显示在对话页后面，可调「模糊程度」「遮罩深浅」，可「移除背景」；无需存储权限。

## 2.1.3（2026-10-20）

- 修复：API 服务在 127.0.0.1 上连不上（本机模式改为监听 IPv4 127.0.0.1）。
- 模型：GGUF 不再单独选引擎，只选后端，NPU 自动用 GenieX，GPU / CPU 用内置引擎；GenieX 未下载时 NPU 置灰。
- 设置：生成、加载选项的不常用项收进「高级」；「记忆与上下文」合为一个入口；资源档配置、资源诊断和调试显示移到 关于 › 开发者选项。
- 聊天：模型加载状态只在输入框上方显示一处。

## 2.1.2（2026-10-20）

- NPU：Gemma 4 预热分配失败时自动用 2048 / 1536 上下文重试；报错附设备信息和更全的原生日志。
- GenieX：修复 GGUF 重新生成没有回答；后端标签简化。
- 文案：模型名更易读（Gemma 4 E2B NPU）；存储、模型、API 页说明精简。

## 2.1.1（2026-10-20）

### NPU（LiteRT-LM）
- 高通 NPU 运行库补装 `libQnnHtpPrepare.so`（Google LiteRT-LM NPU 指南要求），2.1.0 装的旧运行库会提示「需要修复」。
- NPU 初始化失败时，报错里直接附 QNN / FastRPC 原生日志尾部。

### GenieX 引擎（full）
- 接入高通 GenieX 0.8.0：GGUF 可选 NPU / GPU / CPU，支持 AI Hub QAIRT 预编译包与 mmproj 视觉。
- 原生运行库按需下载（设置 › 模型与后端 › GenieX，同意高通许可后下载，约 50 MB），APK 不变大。

### 目录布局
`Download/IRIDIS` 改为 App 资源/配置根目录，只有其中的 `workspace/` 是智能体工作区：

```
Download/IRIDIS/
  models/     文本模型（开启「全部文件访问」时）
  voice/      语音模型（开启「全部文件访问」时；否则仍在应用目录）
  skills/     自定义技能（<名字>/SKILL.md）
  knowledge/  知识库文件
  config/     导出备份与日志时默认打开的位置
  workspace/  智能体工作区（文件工具、命令执行、授权访问都只到这里）
```

- 升级后自动把 `Download/IRIDIS` 根目录下原有的文件和文件夹（上面的保留名除外）移到 `workspace/`，重名的加「（迁移）」后缀，不覆盖。
- 智能体的文件和命令工具不能再读写模型、语音、技能、知识库和备份；技能只能通过「技能」工具读取，知识库只能通过 `kb_search` 检索。

## v2.1.0 — 2026-10-19

首个正式版。**包名改为 `com.iridis`，不能覆盖安装旧版**：请先在旧版 设置 › 备份 导出，安装新版后导入，确认无误再卸载旧版。

### 全新
- 工作区改为 `Download/IRIDIS`，启动时自动从旧目录迁移。
- 备份导出 / 导入（导入前确认内容；API 密钥默认不导出）。
- 消息编辑、重新生成、多版本切换（‹ n/m ›）。
- 长期记忆：默认注入聊天，支持「记住：」命令与「记住这条」。
- 简化知识库：文件放进 `Download/IRIDIS/knowledge`（txt / md / html），BM25 检索，智能体按需调用 `kb_search`，回复下显示引用。
- 浏览器搜索默认谷歌（WebView），遇验证码回退 Bing。
- 触感与提示音（设置 › 外观 › 反馈）。
- 模型共享目录 `Download/IRIDIS/models`（卸载/改包名不丢），存储页一键迁移。

### 改进
- 计划卡与工具卡中文化，回复中不再显示工具调用 JSON。
- 界面简化：回复操作栏 ⋯ 菜单，侧栏底部一行图标导航；文案 IRIS → IRIDIS。
- API：断开即取消、stop 序列、生成中不换模型、CORS / Expect / 错误返回修复。
- 图片输入修复：MNN 发图卡在预填充（计数时重复视觉编码）修复；MNN 图片缩至 512px；含图整段预填充；未读到图片时报错；预填充中停止立即生效；开启知识库时图片丢失；WebP/HEIC 转 JPEG。
- NPU（骁龙 8 Elite SM8750 / Hexagon V79）：型号匹配、原生错误直出、KV 预算、运行库完整性校验。

### 并入 2.0.1–2.0.5
- 温度限速（默认关闭）；视觉输入图片缩放到长边 1024 像素；MNN 启用 KleidiAI、8 Elite 极速档 6 线程；OpenCL 回退显示错误原因；修复 MNN GPU 总回退 CPU。

### 已知限制
- 仅支持 arm64 Android 12+；NPU 加速需骁龙 8 Gen 2 及以上并下载 QNN 运行库。
- 部分新功能（NPU 模型标识、谷歌搜索、知识库、模型目录迁移、备份迁移、触感提示音）尚待更多真机验证。

## v2.0.0-beta — 2026-10-18

首个开源公开测试版（原 IRIS LocalAI，包名 `com.iris.localai` 不变，可覆盖安装旧版）。

### 全新
- 更名 **IRIDIS**：新图标（自适应，深浅两版）与 D9 字标，系统开屏品牌图。
- 首次启动欢迎页：功能介绍 + 免责声明。
- Apache-2.0 开源；设置 › 关于 可查看许可证全文与完整开源组件列表。
- 下载高通 QNN NPU 运行库前需先同意其许可；非商用语音模型在应用内明确标注。

### 改进
- 设置 › 存储空间：总占用与分类占用条（模型、语音、工作区、终端环境、聊天记录等）。
- 智能体：工具调用更稳（误触发防护、工具名纠错、未知工具静默重试）；工具提示词精简，长对话每步 prefill 更省。
- 网页工具 SafeHttp：拒绝局域网/内网地址，防 SSRF。

### 已知限制
- 仅支持 arm64 Android 12+；NPU 加速需骁龙 8 Gen 2 及以上并下载 QNN 运行库。
- SafeHttp 不走系统代理、不解 gzip；HTTPS 主机名校验未在所有机型验证。
- 部分语音模型权重（ZipVoice、Matcha baker、Piper 小雅等）仅限非商业使用。
