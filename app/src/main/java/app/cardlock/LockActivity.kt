package app.cardlock

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.nfc.NfcAdapter
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Full-screen cover shown over a blocked app. Tapping the right card turns that lock off. */
class LockActivity : Activity() {
    private lateinit var store: Store
    private var nfc: NfcAdapter? = null
    private var pkg: String = ""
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
        pkg = intent.getStringExtra("pkg") ?: ""
        val blockers = store.blockersFor(pkg)
        if (blockers.isEmpty()) { finish(); return }
        val label = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { pkg }
        try { icon.setImageDrawable(packageManager.getApplicationIcon(pkg)) } catch (_: Exception) {}
        title.text = "$label is locked"
        sub.text = "Tap the card for " + blockers.joinToString(" or ") { "\"${it.name}\"" } + " to the back of your phone."
        msg.text = if (nfc?.isEnabled == true) "" else "NFC is off. Turn it on in Settings to unlock."
    }

    override fun onResume() {
        super.onResume()
        if (store.blockersFor(pkg).isEmpty()) { finish(); return }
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
        val unlocked = store.unlockMatching(id)
        if (unlocked.isEmpty()) {
            msg.text = "Read ${r.label}. That card isn't linked to a lock guarding this app."
            return
        }
        Toast.makeText(this, "Unlocked " + unlocked.joinToString { it.name }, Toast.LENGTH_SHORT).show()
        if (store.blockersFor(pkg).isEmpty()) {
            packageManager.getLaunchIntentForPackage(pkg)?.let { startActivity(it) }
            finish()
        } else {
            bind()
            msg.text = "Still locked by another lock."
        }
    }

    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
