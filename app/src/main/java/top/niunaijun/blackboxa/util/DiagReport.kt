package top.niunaijun.blackboxa.util

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.OutputStream
import java.util.Date

/**
 * Collects why the app or a virtual app stopped. Nothing is sent anywhere: the text goes only
 * into the file the user picks. Does I/O, so call it off the main thread.
 */
object DiagReport {

    fun write(context: Context, output: OutputStream) {
        output.bufferedWriter().use { out ->
            out.appendLine("Dark Sandbox report, ${Date()}")
            out.appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) ${Build.ID}")
            out.appendLine("${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.joinToString()}")
            try {
                @Suppress("DEPRECATION")
                val info = context.packageManager.getPackageInfo(context.packageName, 4096)
                out.appendLine("Version ${info.versionName}")
                out.appendLine()
                out.appendLine("== Permissions ==")
                info.requestedPermissions?.forEachIndexed { i, name ->
                    if (name.startsWith("android.permission.")) {
                        val granted = (info.requestedPermissionsFlags?.get(i) ?: 0) and 2 != 0
                        out.appendLine("${if (granted) "+" else "-"} ${name.substringAfterLast('.')}")
                    }
                }
            } catch (e: Exception) {
                out.appendLine("Permissions unavailable: $e")
            }

            out.appendLine()
            out.appendLine("== Process exits ==")
            try {
                if (Build.VERSION.SDK_INT >= 30) exits(context, out)
                else out.appendLine("Needs Android 11")
            } catch (e: Exception) {
                out.appendLine("Exit reasons unavailable: $e")
            }

            out.appendLine()
            out.appendLine("== Log ==")
            try {
                // An app only gets log lines of its own user id, which virtual apps share.
                val process = ProcessBuilder(
                    "logcat", "-d", "-v", "threadtime", "-b", "main,system,crash", "-t", "6000"
                ).redirectErrorStream(true).start()
                try {
                    process.inputStream.bufferedReader().forEachLine { out.appendLine(it) }
                } finally {
                    process.destroy()
                }
            } catch (e: Exception) {
                out.appendLine("Log unavailable: $e")
            }
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun exits(context: Context, out: java.io.BufferedWriter) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        var traces = 0
        for (exit in manager.getHistoricalProcessExitReasons(context.packageName, 0, 25)) {
            out.appendLine(
                "${Date(exit.timestamp)} ${exit.processName} reason=${exit.reason} " +
                    "status=${exit.status} ${exit.description ?: ""}"
            )
            // Only the trace of a freeze (ANR) is plain text.
            if (exit.reason == ApplicationExitInfo.REASON_ANR && traces < 2) {
                exit.traceInputStream?.bufferedReader()?.use { reader ->
                    reader.lineSequence().take(400).forEach { out.appendLine(it) }
                    traces++
                }
            }
        }
    }
}
