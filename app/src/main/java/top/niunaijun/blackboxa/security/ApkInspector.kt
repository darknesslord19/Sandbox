package top.niunaijun.blackboxa.security

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.webkit.URLUtil
import top.niunaijun.blackboxa.R
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** Static look at an APK before it is added. It reports capabilities, not malice. */
object ApkInspector {

    enum class Level { LOW, MEDIUM, HIGH }

    data class Report(
        val packageName: String,
        val label: String,
        val icon: Drawable?,
        /** What must be installed: the very file that was inspected when it came from storage. */
        val installSource: String,
        val sha256: String,
        val signerSha256: String?,
        val hasSplits: Boolean,
        val findings: List<Int>,
        val combinations: List<Int>,
        val level: Level
    )

    private const val FLAGS = PackageManager.GET_PERMISSIONS or
        PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS

    @Suppress("DEPRECATION") // GET_SIGNATURES also works for archives on old releases.
    fun inspect(context: Context, source: String): Report {
        val pm = context.packageManager
        val info: PackageInfo
        val apk: File
        val installSource: String
        var hasSplits = false

        if (URLUtil.isValidUrl(source)) {
            val dir = File(context.cacheDir, "inspect")
            dir.deleteRecursively()
            if (!dir.mkdirs()) throw IOException("Cannot create work folder")
            apk = File(dir, "candidate.apk")
            val input = context.contentResolver.openInputStream(Uri.parse(source))
                ?: throw IOException("Cannot open APK")
            input.use { stream -> apk.outputStream().use { stream.copyTo(it) } }
            info = pm.getPackageArchiveInfo(apk.path, FLAGS or PackageManager.GET_SIGNATURES)
                ?: throw IOException("Not a valid APK")
            info.applicationInfo?.let {
                it.sourceDir = apk.path
                it.publicSourceDir = apk.path
            }
            installSource = apk.path
        } else {
            info = pm.getPackageInfo(source, FLAGS or PackageManager.GET_SIGNATURES)
            val app = info.applicationInfo ?: throw IOException("No application info")
            apk = File(app.sourceDir)
            hasSplits = !app.splitSourceDirs.isNullOrEmpty()
            installSource = source
        }

        val requested = info.requestedPermissions?.toSet() ?: emptySet()
        val guards = (info.services?.mapNotNull { it.permission } ?: emptyList()) +
            (info.receivers?.mapNotNull { it.permission } ?: emptyList())
        val all = requested + guards
        fun has(vararg names: String) = names.any { "android.permission.$it" in all }

        val accessibility = has("BIND_ACCESSIBILITY_SERVICE")
        val admin = has("BIND_DEVICE_ADMIN")
        val notifications = has("BIND_NOTIFICATION_LISTENER_SERVICE")
        val overlay = has("SYSTEM_ALERT_WINDOW")
        val sms = has("READ_SMS", "RECEIVE_SMS", "SEND_SMS")
        val internet = has("INTERNET")
        val microphone = has("RECORD_AUDIO")
        val contacts = has("READ_CONTACTS")
        val installs = has("REQUEST_INSTALL_PACKAGES")

        val vpn = has("BIND_VPN_SERVICE")

        val findings = listOfNotNull(
            R.string.risk_vpn.takeIf { vpn },
            R.string.risk_accessibility.takeIf { accessibility },
            R.string.risk_admin.takeIf { admin },
            R.string.risk_notifications.takeIf { notifications },
            R.string.risk_overlay.takeIf { overlay },
            R.string.risk_install.takeIf { installs },
            R.string.block_sms.takeIf { sms },
            R.string.block_call_log.takeIf { has("READ_CALL_LOG") },
            R.string.block_contacts.takeIf { contacts },
            R.string.block_microphone.takeIf { microphone },
            R.string.block_camera.takeIf { has("CAMERA") },
            R.string.block_location.takeIf { has("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION") },
            R.string.risk_storage.takeIf {
                has("MANAGE_EXTERNAL_STORAGE", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE")
            },
            R.string.block_network.takeIf { internet }
        )
        val combinations = listOfNotNull(
            R.string.combo_screen.takeIf { accessibility && overlay },
            R.string.combo_sms.takeIf { sms && internet },
            R.string.combo_spy.takeIf { internet && microphone && contacts },
            R.string.combo_dropper.takeIf { installs && internet }
        )
        val level = when {
            combinations.isNotEmpty() || accessibility || admin -> Level.HIGH
            sms || notifications || overlay || installs || microphone || contacts ||
                vpn || has("READ_CALL_LOG", "MANAGE_EXTERNAL_STORAGE") -> Level.MEDIUM
            else -> Level.LOW
        }

        return Report(
            packageName = info.packageName,
            label = info.applicationInfo?.loadLabel(pm)?.toString() ?: info.packageName,
            icon = info.applicationInfo?.loadIcon(pm),
            installSource = installSource,
            sha256 = apk.inputStream().use { digest(it) },
            signerSha256 = info.signatures?.firstOrNull()?.let {
                digest(it.toByteArray().inputStream())
            },
            hasSplits = hasSplits,
            findings = findings,
            combinations = combinations,
            level = level
        )
    }

    private fun digest(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            md.update(buffer, 0, read)
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
