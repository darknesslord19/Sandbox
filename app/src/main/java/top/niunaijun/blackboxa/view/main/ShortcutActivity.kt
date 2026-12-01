package top.niunaijun.blackboxa.view.main

import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackboxa.security.LaunchGate


class ShortcutActivity : AppCompatActivity() {

    private val hostPermissions = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        BlackBoxCore.get().stopPackage(intent.getStringExtra("pkg"), userId())
        open()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pkg = intent.getStringExtra("pkg")
        if (pkg == null) {
            finish()
            return
        }
        // After a recreation the pending permission result continues the launch.
        if (savedInstanceState != null) return
        lifecycleScope.launch {
            val missing = withContext(Dispatchers.IO) {
                val needs = LaunchGate.inspect(applicationContext, pkg, userId())
                LaunchGate.missingHostPermissions(applicationContext, pkg, userId(), needs)
            }
            if (missing.isEmpty()) open() else hostPermissions.launch(missing)
        }
    }

    private fun userId() = intent.getIntExtra("userId", 0)

    private fun open() {
        BlackBoxCore.get().launchApk(intent.getStringExtra("pkg"), userId())
        finish()
    }
}
