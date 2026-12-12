package com.iris.localai.engine

/**
 * 3.5.3（I-043 / I-023）：llama.cpp 的 OpenCL（Adreno）后端注意力只认 F16 KV；KV 设成 Q8_0 / Q4_0 时
 * 这一步被调度回 CPU，每层来回拷贝，又慢又容易在部分驱动上闪退。高通 GPU 路线（不含 NPU）一律 F16。
 * 纯函数，单测覆盖。
 */
object AdrenoKv {
    fun effective(flash: Boolean, kvType: Int, gpu: Boolean, npu: Boolean, qualcomm: Boolean): Int = when {
        !flash -> 0
        gpu && !npu && qualcomm -> 0
        else -> kvType.coerceIn(0, 2)
    }
}
