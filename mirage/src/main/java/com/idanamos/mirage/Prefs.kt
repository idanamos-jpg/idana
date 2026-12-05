package com.idanamos.mirage

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom

/** All persistent state: PIN hashes, current mode, chosen real launcher, decoy wallpaper. */
class Prefs(context: Context) {

    private val ctx = context.applicationContext
    private val sp = ctx.getSharedPreferences("mirage", Context.MODE_PRIVATE)

    enum class Mode { REAL, DECOY }
    enum class PinResult { REAL, DECOY, WRONG }

    var enabled: Boolean
        get() = sp.getBoolean("enabled", false)
        set(v) { sp.edit().putBoolean("enabled", v).apply() }

    var mode: Mode
        get() = if (sp.getString("mode", "REAL") == "DECOY") Mode.DECOY else Mode.REAL
        set(v) { sp.edit().putString("mode", v.name).commit() }

    var realLauncher: String?
        get() = sp.getString("realLauncher", null)
        set(v) { sp.edit().putString("realLauncher", v).apply() }

    var muteInDecoy: Boolean
        get() = sp.getBoolean("muteInDecoy", true)
        set(v) { sp.edit().putBoolean("muteInDecoy", v).apply() }

    var failCount: Int
        get() = sp.getInt("fails", 0)
        set(v) { sp.edit().putInt("fails", v).apply() }

    var lockedUntil: Long
        get() = sp.getLong("lockedUntil", 0L)
        set(v) { sp.edit().putLong("lockedUntil", v).apply() }

    val hasRealPin get() = sp.contains("realHash")
    val hasDecoyPin get() = sp.contains("decoyHash")
    val ready get() = hasRealPin && hasDecoyPin

    fun setRealPin(pin: String) = store("real", pin)
    fun setDecoyPin(pin: String) = store("decoy", pin)

    fun check(pin: String): PinResult = when {
        matches("real", pin) -> PinResult.REAL
        matches("decoy", pin) -> PinResult.DECOY
        else -> PinResult.WRONG
    }

    /** Would this PIN collide with the other one? */
    fun sameAsOther(which: String, pin: String) = matches(if (which == "real") "decoy" else "real", pin)

    private fun store(key: String, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        sp.edit()
            .putString("${key}Salt", salt.toHex())
            .putString("${key}Hash", hash(salt, pin))
            .apply()
    }

    private fun matches(key: String, pin: String): Boolean {
        val salt = sp.getString("${key}Salt", null)?.fromHex() ?: return false
        val h = sp.getString("${key}Hash", null) ?: return false
        return MessageDigest.isEqual(h.toByteArray(), hash(salt, pin).toByteArray())
    }

    private fun hash(salt: ByteArray, pin: String): String {
        var d = salt + pin.toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        repeat(20000) { d = md.digest(d) }
        return d.toHex()
    }

    // ---- real launcher ----

    /** Every installed home app except this one. */
    fun homeApps(): List<Pair<String, String>> {
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return pm.queryIntentActivities(i, PackageManager.MATCH_ALL)
            .filter { it.activityInfo.packageName != ctx.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .filter { it.first != "com.android.settings" }
    }

    fun resolveRealLauncher(): String? {
        val apps = homeApps().map { it.first }
        realLauncher?.let { if (it in apps) return it }
        val pick = apps.firstOrNull { it == "com.sec.android.app.launcher" }
            ?: apps.firstOrNull { it.contains("launcher") }
            ?: apps.firstOrNull()
        realLauncher = pick
        return pick
    }

    fun realLauncherIntent(): Intent? {
        val pkg = resolveRealLauncher() ?: return null
        val pm = ctx.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
        val ri = pm.queryIntentActivities(i, 0).firstOrNull() ?: return null
        return Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .setComponent(ComponentName(ri.activityInfo.packageName, ri.activityInfo.name))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    // ---- wallpaper ----

    val wallFile get() = File(ctx.filesDir, "wall.jpg")

    fun wallpaper(maxW: Int, maxH: Int): Bitmap? {
        val f = wallFile
        if (!f.exists()) return null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var s = 1
        while (o.outWidth / (s * 2) >= maxW && o.outHeight / (s * 2) >= maxH) s *= 2
        return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
    }

    // ---- do-not-disturb while in decoy ----

    fun enterDecoyQuiet() {
        if (!muteInDecoy) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!nm.isNotificationPolicyAccessGranted) return
        if (!sp.contains("savedFilter")) sp.edit().putInt("savedFilter", nm.currentInterruptionFilter).apply()
        nm.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
    }

    fun leaveDecoyQuiet() {
        if (!sp.contains("savedFilter")) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.isNotificationPolicyAccessGranted) {
            val f = sp.getInt("savedFilter", NotificationManager.INTERRUPTION_FILTER_ALL)
            nm.setInterruptionFilter(if (f == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else f)
        }
        sp.edit().remove("savedFilter").apply()
    }
}

private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
private fun String.fromHex() = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
