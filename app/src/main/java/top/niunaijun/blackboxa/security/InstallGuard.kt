package top.niunaijun.blackboxa.security

import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.sandbox.SandboxPolicy
import top.niunaijun.blackbox.sandbox.SecuritySettings
import top.niunaijun.blackbox.sandbox.SecuritySettings.Option
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.util.toast

/** Runs the security steps between choosing an APK and installing it. */
object InstallGuard {

    fun run(
        fragment: Fragment,
        source: String,
        userId: Int,
        onBusy: (Boolean) -> Unit,
        install: (String) -> Unit
    ) {
        val context = fragment.requireContext().applicationContext
        onBusy(true)
        fragment.viewLifecycleOwner.lifecycleScope.launch {
            val report = try {
                withContext(Dispatchers.IO) { ApkInspector.inspect(context, source) }
            } catch (e: Exception) {
                null
            }
            onBusy(false)
            if (report == null) {
                // Without a package name no rules can be prepared, so do not install.
                toast(R.string.inspect_failed)
                return@launch
            }
            val proceed = {
                if (prepareRules(report.packageName, userId)) {
                    install(report.installSource)
                } else {
                    toast(R.string.sandbox_save_failed)
                }
            }
            if (SecuritySettings.get(Option.RISK_REPORT)) show(fragment, report, proceed)
            else proceed()
        }
    }

    /** New apps get fresh rules; an update keeps the rules the user already chose. */
    private fun prepareRules(packageName: String, userId: Int): Boolean {
        if (BlackBoxCore.get().isInstalled(packageName, userId)) return true
        val policy = SandboxPolicy()
        if (SecuritySettings.get(Option.SAFE_DEFAULTS)) {
            policy.blocked.addAll(
                SandboxPolicy.Group.values().filter { it != SandboxPolicy.Group.NETWORK }
            )
        }
        if (SecuritySettings.get(Option.BLOCK_NETWORK_NEW)) {
            policy.blocked.add(SandboxPolicy.Group.NETWORK)
        }
        // Always written, so rules left over from an earlier install never come back.
        return policy.save(packageName, userId)
    }

    private fun show(fragment: Fragment, report: ApkInspector.Report, proceed: () -> Unit) {
        val context = fragment.requireContext()
        val level = context.getString(
            when (report.level) {
                ApkInspector.Level.HIGH -> R.string.level_high
                ApkInspector.Level.MEDIUM -> R.string.level_medium
                ApkInspector.Level.LOW -> R.string.level_low
            }
        )
        val text = buildString {
            appendLine(report.label)
            appendLine(report.packageName)
            if (report.combinations.isNotEmpty()) {
                appendLine()
                report.combinations.forEach { appendLine("⚠ " + context.getString(it)) }
            }
            appendLine()
            appendLine(context.getString(R.string.report_capabilities))
            if (report.findings.isEmpty()) appendLine(context.getString(R.string.report_none))
            report.findings.forEach { appendLine("• " + context.getString(it)) }
            appendLine()
            appendLine(context.getString(R.string.report_disclaimer))
            if (report.hasSplits) appendLine(context.getString(R.string.report_splits))
            appendLine()
            appendLine("APK SHA-256:")
            appendLine(report.sha256)
            appendLine(context.getString(R.string.report_signer))
            append(report.signerSha256 ?: context.getString(R.string.report_signer_unknown))
        }
        val useVirusTotal = SecuritySettings.get(Option.VIRUSTOTAL)
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(level)
            .setMessage(text)
            .setPositiveButton(R.string.report_install) { _, _ -> proceed() }
            .setNegativeButton(R.string.cancel, null)
        if (useVirusTotal) builder.setNeutralButton("VirusTotal", null)
        val dialog = builder.show()
        if (useVirusTotal) {
            // Replaced after show() so that the report stays open. Only the hash leaves the app.
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                try {
                    context.startActivity(
                        Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://www.virustotal.com/gui/file/" + report.sha256)
                        )
                    )
                } catch (e: Exception) {
                    toast(R.string.no_browser)
                }
            }
        }
    }
}
