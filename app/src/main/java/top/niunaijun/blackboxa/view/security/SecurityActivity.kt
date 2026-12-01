package top.niunaijun.blackboxa.view.security

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.switchmaterial.SwitchMaterial
import top.niunaijun.blackbox.sandbox.SecuritySettings
import top.niunaijun.blackbox.sandbox.SecuritySettings.Option
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.databinding.ActivitySecurityBinding
import top.niunaijun.blackboxa.util.toast

class SecurityActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySecurityBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySecurityBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        setTitle(R.string.security_title)

        bind(binding.riskReport, Option.RISK_REPORT) { render() }
        bind(binding.virustotal, Option.VIRUSTOTAL)
        bind(binding.safeDefaults, Option.SAFE_DEFAULTS)
        bind(binding.networkNew, Option.BLOCK_NETWORK_NEW)
        bind(binding.guestInstall, Option.BLOCK_GUEST_INSTALL)
        bind(binding.allFiles, Option.ALL_FILES_ACCESS) { enabled ->
            // The switch cannot grant or revoke; Android's own screen does that.
            if (enabled != hasFileAccess()) openFileAccess()
            render()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun bind(view: SwitchMaterial, option: Option, after: (Boolean) -> Unit = {}) {
        view.isSaveEnabled = false
        view.isChecked = SecuritySettings.get(option)
        view.setOnCheckedChangeListener { _, checked ->
            if (SecuritySettings.set(option, checked)) {
                after(checked)
            } else {
                toast(R.string.sandbox_save_failed)
            }
        }
    }

    private fun render() {
        binding.virustotal.isEnabled = binding.riskReport.isChecked
        binding.fileStatus.setText(
            when {
                !hasFileAccess() -> R.string.file_status_denied
                binding.allFiles.isChecked -> R.string.file_status_granted
                else -> R.string.file_status_still_granted
            }
        )
    }

    private fun hasFileAccess() =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    private fun appUri() = Uri.parse("package:$packageName")

    private fun openFileAccess() {
        try {
            when {
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, appUri())
                )
                binding.allFiles.isChecked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ->
                    ActivityCompat.requestPermissions(
                        this,
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        ),
                        1
                    )
                else -> openAppDetails()
            }
        } catch (e: Exception) {
            openAppDetails()
        }
    }

    private fun openAppDetails() {
        try {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, appUri()))
        } catch (e: Exception) {
            toast(R.string.file_settings_failed)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        render()
    }

    companion object {
        fun start(context: Context) {
            context.startActivity(Intent(context, SecurityActivity::class.java))
        }
    }
}
