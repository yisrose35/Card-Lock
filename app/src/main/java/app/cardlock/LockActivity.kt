package app.cardlock

import android.app.Activity
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Cover shown over a guarded app. Tapping the right card opens THIS app once; it locks again as
 * soon as you leave it. (Unlocking from inside Card Lock turns the whole lock off instead.)
 */
class LockActivity : Activity() {
    private lateinit var store: Store
    private var nfc: NfcAdapter? = null
    private var pkg: String = ""
    private val satisfied = HashSet<String>()
    private lateinit var icon: ImageView
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var msg: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        store = Store(this)
        nfc = NfcAdapter.getDefaultAdapter(this)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(this@LockActivity, 32), Ui.dp(this@LockActivity, 32), Ui.dp(this@LockActivity, 32), Ui.dp(this@LockActivity, 32))
        }
        icon = ImageView(this)
        col.addView(icon, LinearLayout.LayoutParams(Ui.dp(this, 84), Ui.dp(this, 84)))
        title = Ui.label(this, "", 26f, Ui.TEXT, true).apply { gravity = Gravity.CENTER }
        col.addView(title, Ui.lp(this, 24))
        sub = Ui.label(this, "", 16f, Ui.MUTED).apply { gravity = Gravity.CENTER }
        col.addView(sub, Ui.lp(this, 10))
        msg = Ui.label(this, "", 15f, Ui.AMBER).apply { gravity = Gravity.CENTER }
        col.addView(msg, Ui.lp(this, 20))
        col.addView(Ui.button(this, "Go home", false) { goHome() }, Ui.lp(this, 36, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(col)
        bind()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        bind()
    }

    private fun bind() {
        val newPkg = intent.getStringExtra("pkg") ?: ""
        if (newPkg != pkg) satisfied.clear()
        pkg = newPkg
        val blockers = store.blockersFor(pkg)
        if (blockers.isEmpty()) { finish(); return }
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        try { icon.setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch (_: Exception) {}
        title.text = "$label is locked"
        val need = blockers.filter { it.id !in satisfied }
        sub.text = "Tap the card for " + need.joinToString(" and ") { "\"${it.name}\"" } +
            " to open it once. It locks again when you leave."
        msg.text = if (nfc?.isEnabled == true) "" else "NFC is off. Turn it on in Settings to unlock."
    }

    override fun onResume() {
        super.onResume()
        if (store.blockersFor(pkg).isEmpty() || Passes.has(pkg)) { finish(); return }
        NfcHelper.start(this, nfc) { onCard(it) }
    }

    override fun onPause() {
        super.onPause()
        NfcHelper.stop(this, nfc)
    }

    @Deprecated("Back goes home, not back into the blocked app")
    override fun onBackPressed() = goHome()

    private fun onCard(r: CardResult) {
        val id = r.id
        if (id == null) { msg.text = r.note; return }
        val blockers = store.blockersFor(pkg)
        val hits = blockers.filter { it.hasCard && store.matches(it, id) }
        if (hits.isEmpty()) {
            msg.text = "Read ${r.label}. That card isn't linked to a lock guarding this app."
            return
        }
        hits.forEach { satisfied.add(it.id) }
        if (blockers.all { it.id in satisfied }) {
            Passes.grant(pkg)
            packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
            finish()
        } else {
            bind()
            msg.text = "Good. One more card needed."
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
