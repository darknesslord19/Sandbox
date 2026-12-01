package top.niunaijun.blackboxa.security

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.sandbox.SandboxPolicy
import top.niunaijun.blackbox.sandbox.SecuritySettings
import top.niunaijun.blackbox.sandbox.SecuritySettings.Option
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.databinding.ItemFindingBinding
import top.niunaijun.blackboxa.databinding.SheetRiskReportBinding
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
        val sheet = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val view = SheetRiskReportBinding.inflate(inflater)

        view.icon.setImageDrawable(report.icon)
        view.name.text = report.label
        view.packageName.text = report.packageName

        // A low level is deliberately not shown in green: it does not mean "safe".
        val (title, color, background) = when (report.level) {
            ApkInspector.Level.HIGH ->
                Triple(R.string.level_high, R.color.danger, R.drawable.bg_level_high)
            ApkInspector.Level.MEDIUM ->
                Triple(R.string.level_medium, R.color.warning, R.drawable.bg_level_medium)
            ApkInspector.Level.LOW ->
                Triple(R.string.level_low, R.color.primary_text, R.drawable.bg_level_low)
        }
        view.level.setText(title)
        view.level.setTextColor(ContextCompat.getColor(context, color))
        view.level.setBackgroundResource(background)
        view.level.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_sb_shield, 0, 0, 0)

        view.combinations.isVisible = report.combinations.isNotEmpty()
        view.combinations.text =
            report.combinations.joinToString("\n") { "⚠ " + context.getString(it) }

        val findings = report.findings.ifEmpty { listOf(R.string.report_none) }
        for (finding in findings) {
            val row = ItemFindingBinding.inflate(inflater, view.findings, false).root
            row.setText(finding)
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(finding), 0, 0, 0)
            view.findings.addView(row)
        }

        view.splits.isVisible = report.hasSplits
        view.details.text = buildString {
            appendLine("APK SHA-256")
            appendLine(report.sha256)
            appendLine()
            appendLine(context.getString(R.string.report_signer))
            append(report.signerSha256 ?: context.getString(R.string.report_signer_unknown))
        }
        view.detailsToggle.setOnClickListener {
            val open = !view.details.isVisible
            view.details.isVisible = open
            view.detailsToggle.setText(
                if (open) R.string.report_details_hide else R.string.report_details_show
            )
        }

        view.virusTotal.isVisible = SecuritySettings.get(Option.VIRUSTOTAL)
        view.virusTotal.setOnClickListener {
            // The report stays open. Only the hash leaves the app.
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
        view.cancel.setOnClickListener { sheet.dismiss() }
        view.add.setOnClickListener {
            view.add.isEnabled = false
            sheet.dismiss()
            proceed()
        }

        val lifecycle = fragment.viewLifecycleOwner.lifecycle
        val closeWithView = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_DESTROY) sheet.dismiss()
        }
        lifecycle.addObserver(closeWithView)
        sheet.setOnDismissListener { lifecycle.removeObserver(closeWithView) }

        sheet.setContentView(view.root)
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.show()
    }

    private fun icon(finding: Int) = when (finding) {
        R.string.block_location -> R.drawable.ic_sb_location
        R.string.block_camera -> R.drawable.ic_sb_camera
        R.string.block_microphone -> R.drawable.ic_sb_mic
        R.string.block_contacts -> R.drawable.ic_sb_contacts
        R.string.block_sms -> R.drawable.ic_sb_sms
        R.string.block_call_log -> R.drawable.ic_sb_call_log
        R.string.block_network -> R.drawable.ic_sb_network
        R.string.risk_overlay, R.string.risk_accessibility -> R.drawable.ic_sb_screen
        else -> R.drawable.ic_sb_shield
    }
}
