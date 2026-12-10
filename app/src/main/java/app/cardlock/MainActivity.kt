package app.cardlock

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.LinearLayout

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var root: LinearLayout
    private var nfc: NfcAdapter? = null
    private var status = ""
    private var update: Updater.Info? = null
    private var updateMsg = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        nfc = NfcAdapter.getDefaultAdapter(this)
        root = Ui.page(this)
    }

    override fun onResume() {
        super.onResume()
        render()
        NfcHelper.start(this, nfc) { onCard(it) }
        if (System.currentTimeMillis() - store.lastUpdateCheck > 6 * 3600 * 1000L) checkUpdates(false)
    }

    override fun onPause() {
        super.onPause()
        NfcHelper.stop(this, nfc)
    }

    private fun onCard(r: CardResult) {
        if (store.all().none { it.locked }) return
        val id = r.id
        status = if (id == null) r.note else {
            val un = store.unlockMatching(id)
            if (un.isEmpty()) "Read ${r.label}. That card isn't linked to any lock that's on." else "Unlocked " + un.joinToString { it.name } + "."
        }
        render()
    }

    private fun serviceOn(): Boolean {
        val s = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.split(':').any { it.startsWith("$packageName/") && it.endsWith("BlockerService") }
    }

    private fun checkUpdates(manual: Boolean) {
        store.lastUpdateCheck = System.currentTimeMillis()
        Updater.check { info, err ->
            runOnUiThread {
                update = info
                if (manual) status = when { info != null -> ""; err != null -> err; else -> "You're up to date." }
                render()
            }
        }
    }

    private fun startInstall(u: Updater.Info) {
        if (!packageManager.canRequestPackageInstalls()) {
            status = "Allow Card Lock to install updates, come back, then tap Install again."
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            render()
            return
        }
        updateMsg = "Downloading…"
        render()
        Updater.install(this, u,
            { p -> runOnUiThread { updateMsg = p; render() } },
            { e -> runOnUiThread { updateMsg = ""; status = e; render() } })
    }

    private fun render() {
        root.removeAllViews()
        root.put(Ui.label(this, "Card Lock", 32f, Ui.TEXT, true))
        root.put(Ui.label(this, "Lock apps. Tap a card to unlock.", 15f, Ui.MUTED), 4)

        if (status.isNotEmpty()) root.put(Ui.label(this, status, 15f, Ui.AMBER), 16)

        update?.let { u ->
            val c = Ui.card(this)
            c.put(Ui.label(this, "Update available", 18f, Ui.TEXT, true))
            c.put(Ui.label(this, "Version ${u.name}", 14f, Ui.MUTED), 4)
            if (updateMsg.isNotEmpty()) c.put(Ui.label(this, updateMsg, 15f, Ui.GREEN), 12)
            else c.put(Ui.button(this, "Install update") { startInstall(u) }, 12)
            root.put(c, 20)
        }

        val svc = serviceOn()
        val nfcOn = nfc?.isEnabled == true
        if (!svc || !nfcOn) {
            val c = Ui.card(this)
            c.put(Ui.label(this, "Finish setup", 18f, Ui.TEXT, true))
            if (!svc) {
                c.put(Ui.label(this, "Turn on \"Card Lock blocker\" in Accessibility so Card Lock can tell which app opens. If it's greyed out: Settings > Apps > Card Lock > ⋮ > Allow restricted settings.", 14f, Ui.MUTED), 8)
                c.put(Ui.button(this, "Open Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, 12)
            }
            if (!nfcOn) {
                c.put(Ui.label(this, if (nfc == null) "This phone has no NFC." else "NFC is off. Turn it on to read cards.", 14f, Ui.MUTED), if (svc) 8 else 16)
                if (nfc != null) c.put(Ui.button(this, "Open NFC settings") { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }, 12)
            }
            root.put(c, 20)
        }

        protectionCard()

        root.put(Ui.label(this, "YOUR LOCKS", 12f, Ui.MUTED, true), 28)
        val profiles = store.all()
        if (profiles.isEmpty()) {
            val c = Ui.card(this)
            c.put(Ui.label(this, "No locks yet", 18f, Ui.TEXT, true))
            c.put(Ui.label(this, "A lock is one card plus the apps it guards. Make one for each set of apps, each with its own card.", 14f, Ui.MUTED), 6)
            root.put(c, 10)
        }
        for (p in profiles) root.put(profileCard(p, svc), 12)

        root.put(Ui.button(this, "+  New lock") {
            val p = store.create("Lock ${store.all().size + 1}")
            startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", p.id))
        }, 20)

        val foot = Ui.label(this, "Version ${BuildConfig.VERSION_NAME}  ·  Check for updates", 13f, Ui.MUTED).apply {
            gravity = Gravity.CENTER
            setOnClickListener { checkUpdates(true) }
        }
        root.put(foot, 28)
    }

    private fun protectionCard() {
        val c = Ui.card(this)
        val admin = Protection.isAdmin(this)
        val on = store.hasPin && admin
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.label(this, "Uninstall protection", 18f, Ui.TEXT, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(if (on) Ui.chip(this, "ON", Ui.GREEN) else Ui.chip(this, "OFF", Ui.MUTED))
        c.addView(top)
        fun pin(mode: String) = startActivity(Intent(this, PinActivity::class.java).putExtra("mode", mode))
        if (!store.hasPin) {
            c.put(Ui.label(this, "Set a code. Without it, Card Lock can't be uninstalled or switched off.", 14f, Ui.MUTED), 6)
            c.put(Ui.button(this, "Set a code") { pin("set") }, 12)
        } else {
            if (!admin) {
                c.put(Ui.label(this, "Your code is set, but Android's uninstall block isn't on yet.", 14f, Ui.AMBER), 6)
                c.put(Ui.button(this, "Turn on protection") { startActivity(Protection.adminIntent(this)) }, 12)
            } else {
                c.put(Ui.label(this, "Card Lock can't be uninstalled or switched off without your code.", 14f, Ui.MUTED), 6)
            }
            c.put(Ui.button(this, "Change code", false) { pin("change") }, 12)
            c.put(Ui.button(this, "Remove code", false) { pin("remove") }, 8)
        }
        root.put(c, 20)
    }

    private fun profileCard(p: Profile, svc: Boolean): LinearLayout {
        val c = Ui.card(this)
        val ready = p.hasCard && p.apps.isNotEmpty()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Ui.label(this, p.name, 20f, Ui.TEXT, true), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        top.addView(
            when {
                p.locked -> Ui.chip(this, "LOCKED", Ui.AMBER)
                ready -> Ui.chip(this, "READY", Ui.GREEN)
                else -> Ui.chip(this, "SET UP", Ui.MUTED)
            }
        )
        c.addView(top)
        val apps = "${p.apps.size} app${if (p.apps.size == 1) "" else "s"}"
        c.put(Ui.label(this, (p.cardLabel ?: "No card yet") + "  ·  " + apps, 14f, Ui.MUTED), 4)
        if (p.locked) {
            c.put(Ui.label(this, "Tap this lock's card to unlock.", 14f, Ui.AMBER), 14)
        } else {
            c.put(Ui.button(this, "Lock") {
                status = when {
                    !svc -> "Turn on the blocking service first."
                    !p.hasCard -> "Add a card to \"${p.name}\" first, or you couldn't unlock it."
                    p.apps.isEmpty() -> "Pick at least one app for \"${p.name}\"."
                    else -> { store.update(p.id) { it.locked = true }; "" }
                }
                render()
            }, 14)
        }
        c.setOnClickListener {
            if (p.locked) { status = "Tap that lock's card to unlock it before changing it."; render() }
            else startActivity(Intent(this, ProfileActivity::class.java).putExtra("id", p.id))
        }
        return c
    }
}
