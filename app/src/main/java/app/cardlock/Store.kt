package app.cardlock

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** One card that opens a lock. Only a salted hash is kept, never the card number. */
class CardEntry(val salt: String, val hash: String, val label: String)

/** One lock: its cards (any of them opens it), the apps it guards, and whether it is currently on. */
class Profile(
    val id: String,
    var name: String,
    var apps: Set<String> = emptySet(),
    var locked: Boolean = false,
    var cards: MutableList<CardEntry> = ArrayList(),
) {
    val hasCard: Boolean get() = cards.isNotEmpty()
    val cardsSummary: String
        get() = when (cards.size) { 0 -> "No card yet"; 1 -> cards[0].label; else -> "${cards.size} cards" }
}

/** Everything lives in private app storage. Card numbers are never stored, only a salted hash. */
class Store(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("cardlock2", Context.MODE_PRIVATE)

    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpdateCheck", 0L)
        set(v) { sp.edit().putLong("lastUpdateCheck", v).apply() }

    @Synchronized fun all(): List<Profile> {
        val s = sp.getString("profiles", null) ?: return emptyList()
        return try {
            val a = JSONArray(s)
            (0 until a.length()).map { fromJson(a.getJSONObject(it)) }
        } catch (_: Exception) { emptyList() }
    }

    fun get(id: String): Profile? = all().firstOrNull { it.id == id }

    /** Locks that are on and guard this app. */
    fun blockersFor(pkg: String): List<Profile> = all().filter { it.locked && pkg in it.apps }

    @Synchronized fun create(name: String): Profile {
        val p = Profile(UUID.randomUUID().toString(), name)
        write(all() + p)
        return p
    }

    @Synchronized fun update(id: String, change: (Profile) -> Unit) {
        val l = all()
        l.firstOrNull { it.id == id }?.let { change(it); write(l) }
    }

    @Synchronized fun delete(id: String) = write(all().filter { it.id != id })

    /** Adds a card to a lock. Returns false if this card is already on it. */
    fun addCard(id: String, r: CardResult): Boolean {
        val fp = r.id ?: return false
        var added = false
        update(id) { p ->
            if (!matches(p, fp)) {
                val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
                p.cards.add(CardEntry(
                    Base64.encodeToString(salt, Base64.NO_WRAP),
                    Base64.encodeToString(hash(fp, salt), Base64.NO_WRAP),
                    r.label
                ))
                added = true
            }
        }
        return added
    }

    fun removeCard(id: String, index: Int) = update(id) { if (index in it.cards.indices) it.cards.removeAt(index) }

    /** True if the tapped card is any one of the lock's cards. */
    fun matches(p: Profile, fingerprint: String): Boolean = p.cards.any {
        MessageDigest.isEqual(
            Base64.decode(it.hash, Base64.NO_WRAP),
            hash(fingerprint, Base64.decode(it.salt, Base64.NO_WRAP))
        )
    }

    /** Turns off every lock that is on and uses this card. Returns the ones that were turned off. */
    @Synchronized fun unlockMatching(fingerprint: String): List<Profile> {
        val l = all()
        val done = ArrayList<Profile>()
        for (p in l) if (p.locked && p.hasCard && matches(p, fingerprint)) { p.locked = false; done.add(p) }
        if (done.isNotEmpty()) write(l)
        return done
    }

    // ---- Uninstall-protection code ----
    val hasPin: Boolean get() = sp.contains("pinHash")

    var pinFails: Int
        get() = sp.getInt("pinFails", 0)
        set(v) { sp.edit().putInt("pinFails", v).apply() }

    var pinBlockedUntil: Long
        get() = sp.getLong("pinBlockedUntil", 0L)
        set(v) { sp.edit().putLong("pinBlockedUntil", v).apply() }

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp.edit()
            .putString("pinSalt", Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString("pinHash", Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .apply()
    }

    fun checkPin(pin: String): Boolean {
        val salt = Base64.decode(sp.getString("pinSalt", null) ?: return false, Base64.NO_WRAP)
        val want = Base64.decode(sp.getString("pinHash", null) ?: return false, Base64.NO_WRAP)
        return MessageDigest.isEqual(want, hash(pin, salt))
    }

    fun clearPin() { sp.edit().remove("pinHash").remove("pinSalt").apply() }

    private fun write(l: List<Profile>) {
        sp.edit().putString("profiles", JSONArray(l.map { toJson(it) }).toString()).apply()
    }

    private fun toJson(p: Profile) = JSONObject()
        .put("id", p.id).put("name", p.name).put("locked", p.locked)
        .put("apps", JSONArray(p.apps.toList()))
        .put("cards", JSONArray(p.cards.map { JSONObject().put("salt", it.salt).put("hash", it.hash).put("label", it.label) }))

    private fun fromJson(o: JSONObject): Profile {
        val apps = o.optJSONArray("apps")
        return Profile(
            id = o.getString("id"),
            name = o.optString("name", "Lock"),
            apps = (0 until (apps?.length() ?: 0)).map { apps!!.getString(it) }.toSet(),
            locked = o.optBoolean("locked", false),
            cards = readCards(o),
        )
    }

    private fun readCards(o: JSONObject): MutableList<CardEntry> {
        val out = ArrayList<CardEntry>()
        val a = o.optJSONArray("cards")
        if (a != null) {
            for (i in 0 until a.length()) {
                val c = a.getJSONObject(i)
                out.add(CardEntry(c.getString("salt"), c.getString("hash"), c.optString("label", "Card")))
            }
        } else if (o.optString("hash", "").isNotEmpty()) { // older single-card format
            out.add(CardEntry(o.optString("salt"), o.optString("hash"), o.optString("card", "Card")))
        }
        return out
    }

    private fun hash(fp: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(fp.toCharArray(), salt, 100_000, 256)).encoded
}
