package top.niunaijun.blackboxa.view.sandbox

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.CompoundButton
import androidx.appcompat.app.AppCompatActivity
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.sandbox.SandboxPolicy
import top.niunaijun.blackboxa.R
import top.niunaijun.blackboxa.databinding.ActivitySandboxBinding
import top.niunaijun.blackboxa.util.toast
import java.util.Calendar
import java.util.Date

class SandboxSettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySandboxBinding
    private lateinit var packageId: String
    private var userId = 0
    private val chosen: Calendar = Calendar.getInstance()
    private var dateChanged = false
    private lateinit var policy: SandboxPolicy
    private val switches = mutableMapOf<SandboxPolicy.Group, CompoundButton>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra(EXTRA_PACKAGE)
        if (pkg == null) {
            finish()
            return
        }
        packageId = pkg
        userId = intent.getIntExtra(EXTRA_USER, 0)
        binding = ActivitySandboxBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = intent.getStringExtra(EXTRA_NAME) ?: pkg
        supportActionBar?.setSubtitle(R.string.sandbox_rules)

        policy = SandboxPolicy.load(packageId, userId)
        if (policy.timeMode != SandboxPolicy.TIME_REAL) chosen.timeInMillis = policy.timeValue
        savedInstanceState?.let {
            chosen.timeInMillis = it.getLong(STATE_DATE)
            dateChanged = it.getBoolean(STATE_CHANGED)
        }

        binding.timeMode.check(
            when (policy.timeMode) {
                SandboxPolicy.TIME_FROZEN -> R.id.time_frozen
                SandboxPolicy.TIME_SHIFTED -> R.id.time_shifted
                else -> R.id.time_real
            }
        )
        binding.timeMode.setOnCheckedChangeListener { _, _ -> render() }
        binding.pickDate.setOnClickListener { pickDate() }
        binding.pickTime.setOnClickListener { pickTime() }

        for (group in SandboxPolicy.Group.values()) {
            val allowed = savedInstanceState?.getBoolean(group.name) ?: !policy.isBlocked(group)
            val view = PermissionUi.row(this, group, allowed)
            binding.permissions.addView(view)
            switches[group] = view
        }
        binding.allowAll.setOnClickListener { switches.values.forEach { it.isChecked = true } }
        binding.denyAll.setOnClickListener { switches.values.forEach { it.isChecked = false } }
        binding.androidSettings.setOnClickListener {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null)
                )
            )
        }
        binding.save.setOnClickListener { save() }
        render()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(STATE_DATE, chosen.timeInMillis)
        outState.putBoolean(STATE_CHANGED, dateChanged)
        switches.forEach { (group, view) -> outState.putBoolean(group.name, view.isChecked) }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun selectedMode() = when (binding.timeMode.checkedRadioButtonId) {
        R.id.time_frozen -> SandboxPolicy.TIME_FROZEN
        R.id.time_shifted -> SandboxPolicy.TIME_SHIFTED
        else -> SandboxPolicy.TIME_REAL
    }

    private fun render() {
        val enabled = selectedMode() != SandboxPolicy.TIME_REAL
        binding.pickDate.isEnabled = enabled
        binding.pickTime.isEnabled = enabled
        val date: Date = chosen.time
        binding.pickDate.text = DateFormat.getMediumDateFormat(this).format(date)
        binding.pickTime.text = DateFormat.getTimeFormat(this).format(date)
    }

    private fun pickDate() {
        DatePickerDialog(
            this,
            { _, year, month, day ->
                chosen.set(year, month, day)
                dateChanged = true
                render()
            },
            chosen.get(Calendar.YEAR),
            chosen.get(Calendar.MONTH),
            chosen.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickTime() {
        TimePickerDialog(
            this,
            { _, hour, minute ->
                chosen.set(Calendar.HOUR_OF_DAY, hour)
                chosen.set(Calendar.MINUTE, minute)
                chosen.set(Calendar.SECOND, 0)
                dateChanged = true
                render()
            },
            chosen.get(Calendar.HOUR_OF_DAY),
            chosen.get(Calendar.MINUTE),
            DateFormat.is24HourFormat(this)
        ).show()
    }

    private fun save() {
        val mode = selectedMode()
        // Keep the anchor of a running clock unless the date or mode was changed.
        if (mode != SandboxPolicy.TIME_REAL && (dateChanged || mode != policy.timeMode)) {
            policy.timeValue = chosen.timeInMillis
            policy.timeAnchor = System.currentTimeMillis()
        }
        policy.timeMode = mode
        policy.blocked.clear()
        switches.forEach { (group, view) -> if (!view.isChecked) policy.blocked.add(group) }
        policy.reviewed = true

        if (!policy.save(packageId, userId)) {
            toast(R.string.sandbox_save_failed)
            return
        }
        // Rules are read at process start, so the app has to be restarted.
        BlackBoxCore.get().stopPackage(packageId, userId)
        toast(R.string.sandbox_saved)
        finish()
    }

    companion object {
        private const val EXTRA_PACKAGE = "package"
        private const val EXTRA_NAME = "name"
        private const val EXTRA_USER = "user"
        private const val STATE_DATE = "date"
        private const val STATE_CHANGED = "date_changed"

        fun start(context: Context, packageName: String, name: String, userId: Int) {
            context.startActivity(
                Intent(context, SandboxSettingsActivity::class.java)
                    .putExtra(EXTRA_PACKAGE, packageName)
                    .putExtra(EXTRA_NAME, name)
                    .putExtra(EXTRA_USER, userId)
            )
        }
    }
}
