package com.iris.localai.util

import com.iris.localai.util.diagnostics.*
import com.iris.localai.util.io.*
import com.iris.localai.util.streaming.*
import com.iris.localai.util.thinking.*
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.iris.localai.I18n
import com.iris.localai.R
import java.io.File

/**
 * restarts the app process (used when a native GPU load hangs: the stuck JNI call
 * cannot be interrupted and holds the engine thread). [RestartActivity] runs in its own
 * process, kills the old one and starts the launcher activity again.
 */
object AppRestart {
    fun restore(context: Context, archive: File, workspace: File, memory: File) {
        context.startActivity(Intent(context, RestartActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(RestartActivity.EXTRA_PID, android.os.Process.myPid())
            .putExtra("archive", archive.name).putExtra("workspace", workspace.path).putExtra("memory", memory.path))
    }

    fun restart(context: Context) {
        val i = Intent(context, RestartActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(RestartActivity.EXTRA_PID, android.os.Process.myPid())
        context.startActivity(i)
    }
}

class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, -1)
        if (pid > 0) android.os.Process.killProcess(pid)
        val name = intent.getStringExtra("archive")
        if (name == null) return relaunch()
        val archive = File(cacheDir, name)
        require(name == archive.name && name.startsWith("restore-") && name.endsWith(".zip"))
        setContentView(android.widget.ProgressBar(this))
        Thread({
            val result = try {
                val downloads = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                archive.inputStream().use {
                    Backup.restoreChecked(Backup.dataDir(this), it, File(requireNotNull(intent.getStringExtra("workspace"))),
                        File(requireNotNull(intent.getStringExtra("memory"))), downloads)
                }
            } catch (_: Exception) {
                Backup.Restored(0, 1, false)
            } finally { archive.delete() }
            runOnUiThread {
                val message = when (Backup.after(result)) {
                    Backup.After.RESTART -> return@runOnUiThread relaunch()
                    Backup.After.WARN_THEN_RESTART -> I18n.s(R.string.b710_restore_partial, result.failed)
                    Backup.After.FAILED -> I18n.s(R.string.b710_restore_none, result.failed)
                    Backup.After.RECOVERY_REQUIRED -> I18n.s(R.string.restore_recovery)
                }
                android.app.AlertDialog.Builder(this).setMessage(message).setCancelable(false)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        if (result.recoveryRequired) finish() else relaunch()
                    }.show()
            }
        }, "iridis-restore").start()
    }

    private fun relaunch() {
        packageManager.getLaunchIntentForPackage(packageName)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            startActivity(it)
        }
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object { const val EXTRA_PID = "pid" }
}
