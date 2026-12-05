package com.idanamos.mirage

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.inputmethod.InputMethodManager

/**
 * The engine:
 *  - screen off  -> covers everything with [LockView] and switches to decoy mode (fail-safe)
 *  - real PIN    -> removes the cover, phone continues exactly where it was
 *  - decoy PIN   -> removes the cover and goes to the fake home screen
 *  - in decoy mode every window of a non-allowed app is bounced back to the fake home,
 *    and the notification shade is closed as soon as it is pulled down.
 */
class GuardService : AccessibilityService() {

    companion object {
        @Volatile var instance: GuardService? = null
        val running get() = instance != null
    }

    private lateinit var prefs: Prefs
    private lateinit var wm: WindowManager
    private val main = Handler(Looper.getMainLooper())
    private var lockView: LockView? = null
    private var imePackages = emptySet<String>()

    private val allowedInDecoy = setOf(
        "android",
        "com.android.systemui",               // handled separately
        "com.android.incallui",
        "com.samsung.android.incallui",
        "com.android.server.telecom",
        "com.android.phone",
        "com.samsung.android.app.telephonyui",
    )

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) lock()
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = Prefs(this)
        wm = getSystemService(WindowManager::class.java)
        refreshIme()
        val f = IntentFilter(Intent.ACTION_SCREEN_OFF)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenOff, f, Context.RECEIVER_EXPORTED)
        else registerReceiver(screenOff, f)
        // after a reboot / service restart start locked
        lock()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOff) }
        removeLock()
        instance = null
        super.onDestroy()
    }

    override fun onInterrupt() {}

    val isLocked get() = lockView != null

    /** Show the lock screen now (also used by "test" in settings). */
    fun lock() {
        if (!prefs.enabled || !prefs.ready) return
        prefs.mode = Prefs.Mode.DECOY   // fail-safe: if anything slips past the cover, it's the decoy
        lockView?.let { it.reset(); return }
        val v = LockView(this, prefs) { onPin(it) }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            PixelFormat.OPAQUE
        ).apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        runCatching {
            wm.addView(v, lp)
            lockView = v
        }
    }

    private fun removeLock() {
        lockView?.let { runCatching { wm.removeView(it) } }
        lockView = null
    }

    private fun onPin(r: Prefs.PinResult) {
        when (r) {
            Prefs.PinResult.REAL -> {
                prefs.mode = Prefs.Mode.REAL
                prefs.leaveDecoyQuiet()
                removeLock()
            }
            Prefs.PinResult.DECOY -> {
                prefs.mode = Prefs.Mode.DECOY
                prefs.enterDecoyQuiet()
                performGlobalAction(GLOBAL_ACTION_HOME)
                // let the home screen draw before uncovering, so the real app never flashes
                main.postDelayed({ removeLock() }, 350)
            }
            Prefs.PinResult.WRONG -> {}
        }
    }

    private fun refreshIme() {
        imePackages = runCatching {
            getSystemService(InputMethodManager::class.java).enabledInputMethodList.map { it.packageName }.toSet()
        }.getOrDefault(emptySet())
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return

        if (isLocked) {
            if (pkg == "com.android.systemui") closeShade()
            return
        }
        if (prefs.mode != Prefs.Mode.DECOY || !prefs.enabled) return

        when {
            pkg == packageName -> {}
            pkg == "com.android.systemui" -> closeShade()
            pkg in allowedInDecoy || pkg in imePackages -> {}
            else -> bounce()
        }
    }

    private var lastBounce = 0L
    private fun bounce() {
        val now = System.currentTimeMillis()
        if (now - lastBounce < 250) return
        lastBounce = now
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun closeShade() {
        if (Build.VERSION.SDK_INT >= 31) performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        else performGlobalAction(GLOBAL_ACTION_BACK)
    }
}
