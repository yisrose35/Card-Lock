package app.cardlock

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Checks the project's GitHub release for a newer build and installs it over this one. */
object Updater {
    class Info(val code: Int, val name: String, val url: String)

    fun check(onDone: (Info?, String?) -> Unit) {
        Thread {
            val r = fetch()
            onDone(r.first, r.second)
        }.start()
    }

    private fun fetch(): Pair<Info?, String?> {
        if (BuildConfig.UPDATE_REPO.isEmpty()) return null to "Updates aren't set up for this build."
        return try {
            val c = URL("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/tags/card-lock-latest")
                .openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 10000
            c.readTimeout = 15000
            when (c.responseCode) {
                200 -> {
                    val j = JSONObject(c.inputStream.bufferedReader().readText())
                    val code = Regex("vc=(\\d+)").find(j.optString("body"))?.groupValues?.get(1)?.toIntOrNull()
                        ?: return null to "Couldn't read the update info."
                    val assets = j.getJSONArray("assets")
                    if (code <= BuildConfig.VERSION_CODE || assets.length() == 0) null to null
                    else Info(code, "1.$code", assets.getJSONObject(0).getString("browser_download_url")) to null
                }
                404 -> null to "No update has been published yet."
                else -> null to "Couldn't check for updates (error ${c.responseCode})."
            }
        } catch (e: Exception) {
            null to "Couldn't check for updates. Are you online?"
        }
    }

    fun install(ctx: Context, info: Info, progress: (String) -> Unit, fail: (String) -> Unit) {
        Thread {
            try {
                val f = File(ctx.cacheDir, "update.apk")
                val c = URL(info.url).openConnection() as HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 30000
                val total = c.contentLengthLong
                var lastPct = -10
                c.inputStream.use { input ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(65536)
                        var done = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct >= lastPct + 10) { lastPct = pct; progress("Downloading… $pct%") }
                            }
                        }
                    }
                }
                progress("Installing…")
                commit(ctx, f)
            } catch (e: Exception) {
                fail("Update failed: ${e.message ?: "download error"}")
            }
        }.start()
    }

    private fun commit(ctx: Context, apk: File) {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(ctx.packageName)
        val id = installer.createSession(params)
        installer.openSession(id).use { s ->
            apk.inputStream().use { input ->
                s.openWrite("cardlock", 0, apk.length()).use { out ->
                    input.copyTo(out)
                    s.fsync(out)
                }
            }
            val i = Intent(ctx, InstallReceiver::class.java).setPackage(ctx.packageName)
            val pi = PendingIntent.getBroadcast(ctx, id, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
            s.commit(pi.intentSender)
        }
    }
}
