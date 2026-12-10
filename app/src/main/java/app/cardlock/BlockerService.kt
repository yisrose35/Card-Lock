package app.cardlock

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.InputMethodManager

/**
 * 1. Covers a guarded app when it comes to the front (unless it was opened once with its card).
 * 2. If a code is set, asks for it when Settings or the uninstall dialog is showing Card Lock's own
 *    pages (uninstall, force stop, switching the service off, removing device admin).
 */
class BlockerService : AccessibilityService() {
    private var cacheAt = 0L
    private var homePkgs = emptySet<String>()
    private var imePkgs = emptySet<String>()
    private var lastScan = 0L

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { Passes.clear() }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val f = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(screenOff, f)
    }

    override fun onDestroy() {
        try { unregisterReceiver(screenOff) } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        val store = Store(this)
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) foreground(pkg, store)
        if (store.hasPin && (pkg == "com.android.settings" || pkg.contains("packageinstaller"))) guard(pkg)
    }

    private fun refreshCache() {
        val now = SystemClock.uptimeMillis()
        if (cacheAt != 0L && now - cacheAt < 60_000) return
        cacheAt = now
        try {
            homePkgs = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                .map { it.activityInfo.packageName }.toSet()
            imePkgs = (getSystemService(InputMethodManager::class.java)?.inputMethodList ?: emptyList()).map { it.packageName }.toSet()
        } catch (_: Exception) {}
    }

    private fun foreground(pkg: String, store: Store) {
        refreshCache()
        // Keyboards, the notification shade and system pop-ups don't count as leaving the app.
        if (pkg == "com.android.systemui" || pkg == "android" || pkg in imePkgs) return
        // Going home, or to a different app, ends any one-time pass from before.
        if (pkg in homePkgs || packageManager.getLaunchIntentForPackage(pkg) != null) Passes.clearExcept(pkg)
        if (Passes.has(pkg)) return
        if (store.blockersFor(pkg).isEmpty()) return
        performGlobalAction(GLOBAL_ACTION_HOME)
        startActivity(
            Intent(this, LockActivity::class.java)
                .putExtra("pkg", pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private fun guard(pkg: String) {
        if (System.currentTimeMillis() < Passes.adminUntil) return
        val now = SystemClock.uptimeMillis()
        if (now - lastScan < 400) return
        lastScan = now
        val root = rootInActiveWindow ?: return
        val sb = StringBuilder()
        collect(root, sb, 0, intArrayOf(400))
        val t = sb.toString().lowercase()
        if (!t.contains("card lock")) return
        val hit = if (pkg.contains("packageinstaller")) t.contains("uninstall")
        else KEYWORDS.any { t.contains(it) }
        if (hit) startActivity(
            Intent(this, PinActivity::class.java).putExtra("mode", "gate")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
    }

    private fun collect(n: AccessibilityNodeInfo?, sb: StringBuilder, depth: Int, budget: IntArray) {
        if (n == null || budget[0] <= 0 || depth > 25) return
        budget[0]--
        n.text?.let { sb.append(it).append(' ') }
        n.contentDescription?.let { sb.append(it).append(' ') }
        for (i in 0 until n.childCount) collect(n.getChild(i), sb, depth + 1, budget)
    }

    override fun onInterrupt() {}

    companion object {
        private val KEYWORDS = listOf(
            "uninstall", "force stop", "deactivate", "use card lock", "clear storage", "clear data", "turn off", "disable"
        )
    }
}
