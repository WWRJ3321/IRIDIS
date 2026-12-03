package com.iris.localai.engine.load

/**
 * 3.2.5 vc335：整模型常驻的 MoE（CPU）把手机内存吃光、进程被系统按低内存杀掉之后，下次加载改用
 * 「中间模式」（专家留在文件映射里按需读，其余权重照常常驻），不再常驻整模型。
 *
 * 记号：常驻 MoE 在 CPU 上加载 / 已加载时写一个标记（模型 id），生成中再写一个标记；下次进程启动时
 * 读上一个主进程的退出原因（ApplicationExitInfo）。这里只放判定规则（纯函数，便于单测）。
 */
object MoeLowMemoryKill {
    // android.app.ApplicationExitInfo / ActivityManager.RunningAppProcessInfo 的常量（API 30+，值固定）
    const val REASON_SIGNALED = 2
    const val REASON_LOW_MEMORY = 3
    const val REASON_OTHER = 13
    const val SIGKILL = 9
    /** IMPORTANCE_PERCEPTIBLE：前台、可见、前台服务都 ≤ 它；后台缓存进程（400）被杀不算。 */
    const val IMPORTANCE_PERCEPTIBLE = 230

    private val MEMORY_WORDS = listOf("lmk", "low mem", "lowmem", "memory", "oom", "kswapd", "reclaim")

    /** 退出描述是否在说内存（部分系统用 SIGNALED / OTHER 而非 LOW_MEMORY 记低内存查杀）。 */
    fun memoryDescription(description: String?): Boolean {
        val d = description?.lowercase() ?: return false
        return MEMORY_WORDS.any { it in d }
    }

    /**
     * 上一个主进程是否因内存不足被杀，且当时常驻 MoE 正在用（前台 / 可感知，或正在生成）。
     * [generating] = 被杀时生成标记还在。
     */
    fun lowMemoryKill(reason: Int, status: Int, importance: Int, description: String?, generating: Boolean): Boolean {
        val memory = reason == REASON_LOW_MEMORY ||
            ((reason == REASON_SIGNALED && status == SIGKILL) || reason == REASON_OTHER) && memoryDescription(description)
        if (!memory) return false
        return generating || importance in 1..IMPORTANCE_PERCEPTIBLE
    }

    /** 标记只在「整模型常驻」的 MoE 走 CPU 时写（专家按需 / 中间模式本就省内存）。 */
    fun shouldMark(moe: Boolean, moeCpu: Boolean, cpuBackend: Boolean): Boolean = moe && !moeCpu && cpuBackend
}
