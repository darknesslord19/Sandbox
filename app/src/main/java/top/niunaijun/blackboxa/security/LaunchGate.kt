package top.niunaijun.blackboxa.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.LayoutInflater
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.switchmaterial.SwitchMaterial
import top.niunaijun.blackbox.BlackBoxCore
import top.niunaijun.blackbox.sandbox.SandboxPolicy
import top.niunaijun.blackbox.sandbox.SandboxPolicy.Group
import top.niunaijun.blackboxa.databinding.SheetLaunchBinding
import top.niunaijun.blackboxa.view.sandbox.PermissionUi

/**
 * Virtual apps run under the host's identity, so Android can only give them what the host
 * itself holds. Before a launch this works out which of those the host still has to ask for.
 */
object LaunchGate {

    data class AppNeeds(val permissions: Set<String>, val isVpn: Boolean)

    /** Reads what the virtual app declares. Does file work, so call it off the main thread. */
    fun inspect(context: Context, packageName: String, userId: Int): AppNeeds {
        return try {
            val pm = context.packageManager
            val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES
            val path = BlackBoxCore.getBPackageManager()
                .getApplicationInfo(packageName, 0, userId)?.sourceDir
            val info: PackageInfo = path?.let { pm.getPackageArchiveInfo(it, flags) }
                ?: pm.getPackageInfo(packageName, flags)
            AppNeeds(
                info.requestedPermissions?.toSet() ?: emptySet(),
                info.services?.any { it.permission == Manifest.permission.BIND_VPN_SERVICE } == true
            )
        } catch (e: Exception) {
            // Unknown needs must not stop the launch; nothing extra is requested then.
            AppNeeds(emptySet(), false)
        }
    }

    private fun wanted(group: Group, needs: AppNeeds) =
        if (group == Group.NETWORK) Manifest.permission.INTERNET in needs.permissions
        else needs.permissions.any { group.covers(it) }

    /** Runtime permissions the host lacks but this app's rules allow it to use. */
    fun missingHostPermissions(
        context: Context,
        packageName: String,
        userId: Int,
        needs: AppNeeds
    ): Array<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return emptyArray()
        val policy = SandboxPolicy.load(packageName, userId)
        val result = linkedSetOf<String>()
        for (group in Group.values()) {
            if (group == Group.NETWORK || policy.isBlocked(group) || !wanted(group, needs)) continue
            when (group) {
                // The host targets an old API level, so the storage pair is what covers media.
                Group.MEDIA -> {
                    result.add(Manifest.permission.READ_EXTERNAL_STORAGE)
                    result.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    if (Build.VERSION.SDK_INT >= 33) {
                        result.add("android.permission.READ_MEDIA_AUDIO")
                        result.add("android.permission.READ_MEDIA_VIDEO")
                        result.add("android.permission.READ_MEDIA_IMAGES")
                    }
                }
                Group.LOCATION -> {
                    result.add(Manifest.permission.ACCESS_FINE_LOCATION)
                    result.add(Manifest.permission.ACCESS_COARSE_LOCATION)
                }
                else -> needs.permissions
                    .filter { group.covers(it) }
                    .forEach { result.add(it) }
            }
        }
        val declared = try {
            context.packageManager
                .getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
                .requestedPermissions?.toSet() ?: emptySet()
        } catch (e: Exception) {
            emptySet<String>()
        }
        return result.filter {
            it in declared &&
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()
    }

    /**
     * Shows the first-launch sheet when the app wants something that is switched off, or is a
     * VPN app. Returns the dialog, or null if [proceed] was called straight away.
     */
    fun review(
        context: Context,
        packageName: String,
        userId: Int,
        label: String,
        needs: AppNeeds,
        proceed: () -> Unit
    ): BottomSheetDialog? {
        val policy = SandboxPolicy.load(packageName, userId)
        val off = Group.values().filter { policy.isBlocked(it) && wanted(it, needs) }
        if (policy.reviewed || (off.isEmpty() && !needs.isVpn)) {
            proceed()
            return null
        }

        val sheet = BottomSheetDialog(context)
        val view = SheetLaunchBinding.inflate(LayoutInflater.from(context))
        view.name.text = label
        view.vpnWarning.isVisible = needs.isVpn
        view.hint.isVisible = off.isNotEmpty()
        view.allowAll.isVisible = off.isNotEmpty()
        val switches = mutableMapOf<Group, SwitchMaterial>()
        for (group in off) {
            val row = PermissionUi.row(context, group, false)
            view.permissions.addView(row)
            switches[group] = row
        }
        view.allowAll.setOnClickListener { switches.values.forEach { it.isChecked = true } }
        view.cancel.setOnClickListener { sheet.dismiss() }
        view.open.setOnClickListener {
            view.open.isEnabled = false
            switches.forEach { (group, row) -> if (row.isChecked) policy.blocked.remove(group) }
            policy.reviewed = true
            policy.save(packageName, userId)
            // Rules are read when the process starts.
            BlackBoxCore.get().stopPackage(packageName, userId)
            sheet.dismiss()
            proceed()
        }
        sheet.setContentView(view.root)
        sheet.behavior.skipCollapsed = true
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.show()
        return sheet
    }
}
