package app.cardlock

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.nfc.NfcAdapter
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.LinearLayout

/** Edit one lock: its name, its card and its apps. Locked locks can't be edited. */
class ProfileActivity : Activity() {
    private lateinit var store: Store
    private lateinit var root: LinearLayout
    private lateinit var id: String
    private var nfc: NfcAdapter? = null
    private var registering = false
    private var msg = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getStringExtra("id")
        if (pid == null) { finish(); return }
        id = pid
        store = Store(this)
        nfc = NfcAdapter.getDefaultAdapter(this)
        root = Ui.page(this)
    }

    override fun onResume() {
        super.onResume()
        render()
        NfcHelper.start(this, nfc) { onCard(it) }
    }

    override fun onPause() {
        super.onPause()
        NfcHelper.stop(this, nfc)
    }

    private fun onCard(r: CardResult) {
        val p = store.get(id) ?: return
        val rid = r.id
        if (rid == null) { msg = r.note; render(); return }
        if (p.locked) {
            if (store.matches(p, rid)) store.update(id) { it.locked = false; msg = "Unlocked." } else msg = "Read ${r.label}. That's not this lock's card."
        } else if (registering) {
            msg = if (store.addCard(id, r)) "Added ${r.label}. Tap another card to add it too, or press Done."
            else "${r.label} is already on this lock."
        } else {
            msg = "Read ${r.label}. " + when {
                !p.hasCard -> "No card is saved for this lock yet."
                store.matches(p, rid) -> "It matches this lock ✓"
                else -> "It does NOT match this lock's card."
            }
        }
        render()
    }

    private fun render() {
        root.removeAllViews()
        val p = store.get(id) ?: run { finish(); return }
        root.put(Ui.label(this, "‹  Back", 16f, Ui.MUTED).apply { setOnClickListener { finish() } })

        if (p.locked) {
            root.put(Ui.label(this, p.name, 30f, Ui.TEXT, true), 20)
            root.put(Ui.chip(this, "LOCKED", Ui.AMBER), 10)
            root.put(Ui.label(this, "Tap this lock's card to unlock it before making changes.", 16f, Ui.MUTED), 16)
            if (msg.isNotEmpty()) root.put(Ui.label(this, msg, 15f, Ui.AMBER), 12)
            return
        }

        root.put(Ui.label(this, "NAME", 12f, Ui.MUTED, true), 24)
        val et = Ui.input(this, "Name this lock").apply { setText(p.name) }
        et.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { store.update(id) { it.name = s.toString().trim().ifEmpty { "Lock" } } }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        root.put(et, 8)

        root.put(Ui.label(this, "CARDS", 12f, Ui.MUTED, true), 24)
        val cc = Ui.card(this)
        cc.put(Ui.label(this, if (p.cards.size == 1) "1 card" else if (p.cards.isEmpty()) "No card yet" else "${p.cards.size} cards", 20f, Ui.TEXT, true))
        cc.put(Ui.label(this, "Any one of these opens the lock.", 14f, Ui.MUTED), 4)
        p.cards.forEachIndexed { i, card ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
            row.addView(Ui.label(this, card.label, 16f), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(Ui.label(this, "Remove", 14f, Ui.RED, true).apply {
                setPadding(Ui.dp(context, 12), Ui.dp(context, 8), 0, Ui.dp(context, 8))
                setOnClickListener { store.removeCard(this@ProfileActivity.id, i); msg = ""; render() }
            })
            cc.put(row, 10)
        }
        if (registering) {
            cc.put(Ui.label(this, "Hold a card flat against the back of the phone…", 15f, Ui.GREEN), 14)
            cc.put(Ui.button(this, "Done", false) { registering = false; render() }, 10)
        } else {
            cc.put(Ui.label(this, "Tap any card anytime to test it.", 14f, Ui.MUTED), 12)
            cc.put(Ui.button(this, "Add a card") { registering = true; msg = ""; render() }, 10)
        }
        if (msg.isNotEmpty()) cc.put(Ui.label(this, msg, 14f, Ui.AMBER), 12)
        root.put(cc, 8)

        root.put(Ui.label(this, "APPS", 12f, Ui.MUTED, true), 24)
        val ac = Ui.card(this)
        ac.put(Ui.label(this, "${p.apps.size} app${if (p.apps.size == 1) "" else "s"} blocked", 20f, Ui.TEXT, true))
        ac.put(Ui.label(this, "Tip: add Settings to the list so the lock can't just be switched off.", 14f, Ui.MUTED), 4)
        ac.put(Ui.button(this, "Choose apps", false) {
            startActivity(Intent(this, AppPickerActivity::class.java).putExtra("id", id))
        }, 14)
        root.put(ac, 8)

        root.put(Ui.button(this, "Lock now") {
            val svcOn = (android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
                .split(':').any { it.startsWith("$packageName/") && it.endsWith("BlockerService") }
            val m = when {
                !svcOn -> "Turn on the blocking service first (on the main screen)."
                !p.hasCard -> "Add a card first, or you couldn't unlock it."
                p.apps.isEmpty() -> "Pick at least one app first."
                else -> null
            }
            if (m != null) { msg = m; render() } else { store.update(id) { it.locked = true }; finish() }
        }, 28)

        root.put(Ui.button(this, "Delete this lock", false) {
            AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Delete \"${p.name}\"?")
                .setMessage("The card and app list for this lock will be removed.")
                .setPositiveButton("Delete") { _, _ -> store.delete(id); finish() }
                .setNegativeButton("Cancel", null)
                .show()
        }.apply { (this as android.widget.TextView).setTextColor(Ui.RED) }, 12)
    }
}
