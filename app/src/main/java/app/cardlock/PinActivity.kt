package app.cardlock

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

/** Enter or set the uninstall-protection code. Modes: set, change, remove, gate (asked by the guard). */
class PinActivity : Activity() {
    private lateinit var store: Store
    private lateinit var mode: String
    private val fields = ArrayList<EditText>()
    private lateinit var msg: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.style(this)
        store = Store(this)
        buildFor(intent.getStringExtra("mode") ?: "gate")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if ((intent.getStringExtra("mode") ?: "gate") != mode) buildFor(intent.getStringExtra("mode") ?: "gate")
    }

    private fun buildFor(m: String) {
        mode = m
        fields.clear()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(this@PinActivity, 32), Ui.dp(this@PinActivity, 32), Ui.dp(this@PinActivity, 32), Ui.dp(this@PinActivity, 32))
        }
        val title = when (mode) {
            "set" -> "Set a code"
            "change" -> "Change code"
            "remove" -> "Remove code"
            else -> "Enter your code"
        }
        val sub = when (mode) {
            "set" -> "4 to 8 digits. You'll need it to uninstall Card Lock or switch it off."
            "change" -> "Enter your current code, then a new one."
            "remove" -> "Enter your code to turn uninstall protection off."
            else -> "Card Lock is protected. Enter your code to continue."
        }
        col.addView(Ui.label(this, title, 26f, Ui.TEXT, true).apply { gravity = Gravity.CENTER })
        col.put(Ui.label(this, sub, 15f, Ui.MUTED).apply { gravity = Gravity.CENTER }, 10)
        val hints = when (mode) {
            "set" -> listOf("New code", "Repeat code")
            "change" -> listOf("Current code", "New code", "Repeat new code")
            else -> listOf("Code")
        }
        for (h in hints) {
            val et = Ui.input(this, h).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                filters = arrayOf(InputFilter.LengthFilter(8))
                gravity = Gravity.CENTER
                textSize = 22f
            }
            fields.add(et)
            col.put(et, 14)
        }
        msg = Ui.label(this, "", 15f, Ui.AMBER).apply { gravity = Gravity.CENTER }
        col.put(msg, 14)
        col.put(Ui.button(this, "Continue") { submit() }, 20)
        col.put(Ui.button(this, "Cancel", false) { cancel() }, 10)
        setContentView(col)
        fields.firstOrNull()?.requestFocus()
    }

    @Deprecated("Back cancels")
    override fun onBackPressed() = cancel()

    private fun cancel() {
        if (mode == "gate") {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        finish()
    }

    private fun verify(code: String): Boolean {
        val now = System.currentTimeMillis()
        if (now < store.pinBlockedUntil) {
            msg.text = "Too many tries. Wait ${(store.pinBlockedUntil - now) / 1000 + 1}s."
            return false
        }
        if (store.checkPin(code)) { store.pinFails = 0; return true }
        store.pinFails = store.pinFails + 1
        if (store.pinFails >= 5) {
            store.pinFails = 0
            store.pinBlockedUntil = now + 60_000
            msg.text = "Too many tries. Wait 60s."
        } else msg.text = "That's not the code."
        return false
    }

    private fun validNew(a: String, b: String): Boolean {
        if (a.length < 4) { msg.text = "Use 4 to 8 digits."; return false }
        if (a != b) { msg.text = "The two codes don't match."; return false }
        return true
    }

    private fun submit() {
        val v = fields.map { it.text.toString() }
        when (mode) {
            "set" -> if (validNew(v[0], v[1])) {
                store.setPin(v[0])
                if (!Protection.isAdmin(this)) startActivity(Protection.adminIntent(this))
                finish()
            }
            "change" -> if (verify(v[0]) && validNew(v[1], v[2])) { store.setPin(v[1]); finish() }
            "remove" -> if (verify(v[0])) { store.clearPin(); Protection.removeAdmin(this); finish() }
            else -> if (verify(v[0])) { Passes.adminUntil = System.currentTimeMillis() + 3 * 60_000L; finish() }
        }
    }
}
