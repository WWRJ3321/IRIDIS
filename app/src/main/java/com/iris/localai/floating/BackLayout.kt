package com.iris.localai.floating

import android.content.Context
import android.view.KeyEvent
import android.widget.LinearLayout

/** 4.0.0 Beta8：悬浮菜单 / 面板拿到焦点时，返回键先关掉自己，不穿透到下层应用。 */
class BackLayout(context: Context, private val onBack: () -> Unit) : LinearLayout(context) {
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}
