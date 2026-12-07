package com.iris.localai.ui.feedback

/**
 * 3.4.0：「已复制」只在 Android 12 及以下提示——Android 13 起系统复制时自己会弹预览，App 再弹一次是重复。
 */
object CopyFeedback {
    /** 系统自带复制提示的最低版本（Android 13）。 */
    const val SYSTEM_SHOWS_FROM_SDK = 33
    fun needed(sdk: Int): Boolean = sdk < SYSTEM_SHOWS_FROM_SDK
    fun toast(ctx: android.content.Context, text: String) {
        if (needed(android.os.Build.VERSION.SDK_INT)) runCatching { android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_SHORT).show() }
    }
}
