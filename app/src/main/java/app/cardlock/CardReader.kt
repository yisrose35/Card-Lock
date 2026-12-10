package app.cardlock

import android.app.Activity
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import java.io.ByteArrayOutputStream

/** What a tap produced. id is null when the card couldn't be used; note says why. */
class CardResult(val id: String?, val label: String, val note: String)

object NfcHelper {
    fun start(a: Activity, nfc: NfcAdapter?, onCard: (CardResult) -> Unit) {
        try {
            nfc?.enableReaderMode(
                a,
                NfcAdapter.ReaderCallback { tag ->
                    val r = CardReader.read(tag)
                    a.runOnUiThread { onCard(r) }
                },
                NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or
                    NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK or NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS,
                null
            )
        } catch (_: Exception) {}
    }

    fun stop(a: Activity, nfc: NfcAdapter?) {
        try { nfc?.disableReaderMode(a) } catch (_: Exception) {}
    }
}

/**
 * Turns a tapped card into a stable identity.
 * Bank cards: reads the card number from the chip (standard EMV handshake) and uses that.
 * Non-bank tags (key cards, stickers): uses the tag's serial number, unless it is random.
 * A bank card that fails to read is NEVER downgraded to its serial number, because that would
 * give a different identity than the one saved and the unlock would be refused.
 */
object CardReader {
    private class Emv(val isEmv: Boolean, val pan: String?)

    private val KNOWN_AIDS = listOf(
        "A0000000031010", "A0000000032010", "A0000000041010", "A0000000042203", "A0000000043060",
        "A00000002501", "A0000001523010", "A0000000651010", "A0000002771010"
    )

    fun read(tag: Tag): CardResult {
        val iso = IsoDep.get(tag)
        if (iso != null) {
            try {
                iso.connect()
                iso.timeout = 4000
                val e = readEmv(iso)
                if (e.pan != null) return CardResult("pan:${e.pan}", "••${e.pan.takeLast(4)}", "Bank card read.")
                if (e.isEmv) return CardResult(null, "", "That card answered but wouldn't share its number. Try another card, or an NFC sticker.")
            } catch (_: Exception) {
                return CardResult(null, "", "The card moved too soon. Hold it still against the back of the phone and try again.")
            } finally {
                try { iso.close() } catch (_: Exception) {}
            }
        }
        val id = tag.id
        if (id == null || id.isEmpty()) return CardResult(null, "", "Couldn't read that.")
        if (id.size == 4 && id[0] == 0x08.toByte())
            return CardResult(null, "", "That tag uses a random ID, so it can't be used as a key. Try a different card or an NFC sticker.")
        return CardResult("uid:" + hex(id), "Tag " + hex(id).takeLast(4), "Used the tag's ID.")
    }

    private fun readEmv(iso: IsoDep): Emv {
        var isEmv = false
        val aids = LinkedHashSet<String>()
        val ppse = tx(iso, select("2PAY.SYS.DDF01".toByteArray(Charsets.US_ASCII)))
        if (ppse != null) {
            isEmv = true
            tlvs(ppse).filter { it.first == 0x4F }.forEach { aids.add(hex(it.second)) }
        }
        aids.addAll(KNOWN_AIDS)
        for (aid in aids) {
            val fci = tx(iso, select(unhex(aid))) ?: continue
            isEmv = true
            val data = pdolData(tlvs(fci).firstOrNull { it.first == 0x9F38 }?.second)
            var gpo = tx(iso, gpoCmd(data))
            if (gpo == null && data.isNotEmpty()) gpo = tx(iso, gpoCmd(ByteArray(0)))
            var afl: ByteArray? = null
            if (gpo != null) {
                val t = tlvs(gpo)
                pan(t)?.let { return Emv(true, it) }
                afl = t.firstOrNull { it.first == 0x94 }?.second
                    ?: t.firstOrNull { it.first == 0x80 }?.second?.takeIf { it.size > 2 }?.let { it.copyOfRange(2, it.size) }
            }
            // No (usable) file list: sweep the usual record locations instead.
            val ranges = if (afl != null && afl.size >= 4) {
                (0 until afl.size / 4).map { i ->
                    Triple((afl[i * 4].toInt() and 0xFF) shr 3, afl[i * 4 + 1].toInt() and 0xFF, afl[i * 4 + 2].toInt() and 0xFF)
                }
            } else (1..4).map { Triple(it, 1, 4) }
            for ((sfi, first, last) in ranges) {
                for (rec in first..last) {
                    val r = tx(iso, byteArrayOf(0x00, 0xB2.toByte(), rec.toByte(), ((sfi shl 3) or 4).toByte(), 0)) ?: continue
                    pan(tlvs(r))?.let { return Emv(true, it) }
                }
            }
        }
        return Emv(isEmv, null)
    }

    private fun pan(list: List<Pair<Int, ByteArray>>): String? {
        for ((t, v) in list) {
            when (t) {
                0x5A -> hex(v).trimEnd('F').takeIf { it.length in 12..19 }?.let { return it }
                0x57, 0x9F6B -> hex(v).substringBefore('D').takeIf { it.length in 12..19 }?.let { return it }
            }
        }
        return null
    }

    private fun gpoCmd(data: ByteArray) =
        byteArrayOf(0x80.toByte(), 0xA8.toByte(), 0, 0, (data.size + 2).toByte(), 0x83.toByte(), data.size.toByte()) +
            data + byteArrayOf(0)

    /** Fills the card's requested terminal data (PDOL) with harmless values. */
    private fun pdolData(pdol: ByteArray?): ByteArray {
        if (pdol == null) return ByteArray(0)
        val out = ByteArrayOutputStream()
        try {
            var i = 0
            while (i < pdol.size) {
                var tag = pdol[i++].toInt() and 0xFF
                if ((tag and 0x1F) == 0x1F) tag = (tag shl 8) or (pdol[i++].toInt() and 0xFF)
                val len = pdol[i++].toInt() and 0xFF
                val d = ByteArray(len)
                when (tag) {
                    0x9F66 -> if (len >= 4) d[0] = 0x27
                    0x9F1A, 0x5F2A -> if (len >= 2) { d[0] = 0x08; d[1] = 0x40 }
                }
                out.write(d)
            }
        } catch (_: Exception) { return ByteArray(0) }
        return out.toByteArray()
    }

    private fun select(name: ByteArray) =
        byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, name.size.toByte()) + name + byteArrayOf(0)

    private fun tx(iso: IsoDep, cmd: ByteArray): ByteArray? {
        val r = iso.transceive(cmd)
        if (r.size < 2) return null
        val sw1 = r[r.size - 2].toInt() and 0xFF
        val sw2 = r[r.size - 1].toInt() and 0xFF
        return if (sw1 == 0x90 && sw2 == 0x00) r.copyOfRange(0, r.size - 2) else null
    }

    private fun tlvs(b: ByteArray): List<Pair<Int, ByteArray>> {
        val out = ArrayList<Pair<Int, ByteArray>>()
        try { parse(b, 0, b.size, out) } catch (_: Exception) {}
        return out
    }

    private fun parse(b: ByteArray, start: Int, end: Int, out: MutableList<Pair<Int, ByteArray>>) {
        var i = start
        while (i < end) {
            var tag = b[i++].toInt() and 0xFF
            if (tag == 0x00 || tag == 0xFF) continue
            val constructed = (tag and 0x20) != 0
            if ((tag and 0x1F) == 0x1F) {
                var nb: Int
                do {
                    if (i >= end) return
                    nb = b[i++].toInt() and 0xFF
                    tag = (tag shl 8) or nb
                } while ((nb and 0x80) != 0)
            }
            if (i >= end) return
            var len = b[i++].toInt() and 0xFF
            if ((len and 0x80) != 0) {
                val n = len and 0x7F
                len = 0
                repeat(n) { if (i >= end) return; len = (len shl 8) or (b[i++].toInt() and 0xFF) }
            }
            if (len < 0 || i + len > end) return
            out.add(tag to b.copyOfRange(i, i + len))
            if (constructed) parse(b, i, i + len, out)
            i += len
        }
    }

    private fun hex(b: ByteArray) = b.joinToString("") { "%02X".format(it) }
    private fun unhex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}
