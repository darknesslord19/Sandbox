package top.niunaijun.blackboxa.view.sandbox

import android.content.Context
import android.view.View
import com.google.android.material.switchmaterial.SwitchMaterial
import top.niunaijun.blackbox.sandbox.SandboxPolicy.Group
import top.niunaijun.blackboxa.R

/** Rows shared by the rules screen and the first-launch sheet. On means allowed. */
object PermissionUi {

    fun row(context: Context, group: Group, allowed: Boolean): SwitchMaterial {
        val density = context.resources.displayMetrics.density
        return SwitchMaterial(context).apply {
            setText(label(group))
            id = View.generateViewId()
            isSaveEnabled = false
            isChecked = allowed
            minHeight = (56 * density).toInt()
            textSize = 15f
            setCompoundDrawablesRelativeWithIntrinsicBounds(icon(group), 0, 0, 0)
            compoundDrawablePadding = (16 * density).toInt()
        }
    }

    fun icon(group: Group) = when (group) {
        Group.NETWORK -> R.drawable.ic_sb_network
        Group.LOCATION -> R.drawable.ic_sb_location
        Group.CAMERA -> R.drawable.ic_sb_camera
        Group.MICROPHONE -> R.drawable.ic_sb_mic
        Group.CONTACTS -> R.drawable.ic_sb_contacts
        Group.CALENDAR -> R.drawable.ic_sb_calendar
        Group.SMS -> R.drawable.ic_sb_sms
        Group.CALL_LOG -> R.drawable.ic_sb_call_log
        Group.PHONE -> R.drawable.ic_sb_phone
        Group.MEDIA -> R.drawable.ic_sb_media
    }

    fun label(group: Group) = when (group) {
        Group.NETWORK -> R.string.block_network
        Group.LOCATION -> R.string.block_location
        Group.CAMERA -> R.string.block_camera
        Group.MICROPHONE -> R.string.block_microphone
        Group.CONTACTS -> R.string.block_contacts
        Group.CALENDAR -> R.string.block_calendar
        Group.SMS -> R.string.block_sms
        Group.CALL_LOG -> R.string.block_call_log
        Group.PHONE -> R.string.block_phone
        Group.MEDIA -> R.string.block_media
    }
}
