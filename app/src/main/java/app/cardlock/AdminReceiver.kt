package app.cardlock

import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent

/** Being a device admin is what makes Android refuse to uninstall the app until it is switched off. */
class AdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        "Card Lock will no longer be protected from uninstall."
}

object Protection {
    private fun component(c: Context) = ComponentName(c, AdminReceiver::class.java)
    private fun dpm(c: Context) = c.getSystemService(DevicePolicyManager::class.java)

    fun isAdmin(c: Context): Boolean = try { dpm(c).isAdminActive(component(c)) } catch (_: Exception) { false }

    fun adminIntent(c: Context): Intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
        .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, component(c))
        .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "Stops Card Lock from being uninstalled without your code.")

    fun removeAdmin(c: Context) { try { dpm(c).removeActiveAdmin(component(c)) } catch (_: Exception) {} }
}
