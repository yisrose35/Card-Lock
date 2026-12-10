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

/** One lock: a card, the apps it guards, and whether it is currently on. */
class Profile(
    val id: String,
    var name: String,
    var apps: Set<String> = emptySet(),
    var locked: Boolean = false,
    var salt: String? = null,
    var hash: String? = null,
    var cardLabel: String? = null,
) {
    val hasCard: Boolean get() = hash != null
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

    fun setCard(id: String, r: CardResult) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val h = hash(r.id ?: return, salt)
        update(id) {
            it.salt = Base64.encodeToString(salt, Base64.NO_WRAP)
            it.hash = Base64.encodeToString(h, Base64.NO_WRAP)
            it.cardLabel = r.label
        }
    }

    fun matches(p: Profile, fingerprint: String): Boolean {
        val salt = Base64.decode(p.salt ?: return false, Base64.NO_WRAP)
        val want = Base64.decode(p.hash ?: return false, Base64.NO_WRAP)
        return MessageDigest.isEqual(want, hash(fingerprint, salt))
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
        .put("salt", p.salt ?: "").put("hash", p.hash ?: "").put("card", p.cardLabel ?: "")

    private fun fromJson(o: JSONObject): Profile {
        val apps = o.optJSONArray("apps")
        return Profile(
            id = o.getString("id"),
            name = o.optString("name", "Lock"),
            apps = (0 until (apps?.length() ?: 0)).map { apps!!.getString(it) }.toSet(),
            locked = o.optBoolean("locked", false),
            salt = o.optString("salt", "").ifEmpty { null },
            hash = o.optString("hash", "").ifEmpty { null },
            cardLabel = o.optString("card", "").ifEmpty { null },
        )
    }

    private fun hash(fp: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(fp.toCharArray(), salt, 100_000, 256)).encoded
}
