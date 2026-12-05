package com.idanamos.mirage

import android.app.Activity
import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Setup & settings. Only usable in real mode – in decoy mode it closes itself. */
class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var list: LinearLayout

    private val bg = 0xFF0F1622.toInt()
    private val card = 0xFF1A2333.toInt()
    private val accent = 0xFF3FA0FF.toInt()
    private val ok = 0xFF3CCB7F.toInt()
    private val warn = 0xFFFFB547.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        val scroll = ScrollView(this).apply { setBackgroundColor(bg) }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(24), dp(18), dp(40))
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(list)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        if (prefs.enabled && prefs.mode == Prefs.Mode.DECOY) {
            finish()
            startActivity(Intent(this, HomeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        build()
    }

    private fun build() {
        list.removeAllViews()
        list.addView(text("מסווה", 28f, bold = true, gravity = Gravity.START))
        list.addView(text("מסך נעילה עם שני קודים. ה-PIN האמיתי פותח את הטלפון שלך. ה-PIN הדמי פותח מסך בית מדומה, בלי שום מידע אמיתי.",
            14f, 0xBBFFFFFF.toInt(), gravity = Gravity.START).apply { setPadding(0, dp(6), 0, dp(18)) })

        val homeIsUs = isDefaultHome()
        val nm = getSystemService(NotificationManager::class.java)

        step(1, "PIN אמיתי", if (prefs.hasRealPin) "מוגדר" else "פותח את הטלפון האמיתי", prefs.hasRealPin,
            if (prefs.hasRealPin) "שינוי" else "הגדרה") { askPin("real") }

        step(2, "PIN דמי", if (prefs.hasDecoyPin) "מוגדר" else "פותח את מסך הדמי", prefs.hasDecoyPin,
            if (prefs.hasDecoyPin) "שינוי" else "הגדרה") { askPin("decoy") }

        step(3, "הפעלת שירות הנגישות",
            if (GuardService.running) "פעיל" else "הגדרות ← נגישות ← אפליקציות מותקנות ← מסווה ← הפעל.\nאם האפשרות אפורה: פרטי אפליקציה ← ⋮ ← \"אפשר הגדרות מוגבלות\".",
            GuardService.running, "פתח") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        step(4, "מסווה כמסך הבית", if (homeIsUs) "מוגדר" else "בחר \"מסווה\" כאפליקציית הבית. בזמן אמת היא מעבירה מיד למסך הבית הרגיל שלך.",
            homeIsUs, "פתח") {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        }

        val launcherName = prefs.homeApps().firstOrNull { it.first == prefs.resolveRealLauncher() }?.second ?: "לא נמצא"
        step(5, "מסך הבית האמיתי", launcherName, prefs.resolveRealLauncher() != null, "בחר") { pickLauncher() }

        step(6, "נעילת סמסונג", "הגדרות ← מסך נעילה ← סוג נעילת מסך ← \"ללא\" או \"החלקה\". אחרת יופיעו שני מסכי נעילה.",
            null, "פתח") {
            runCatching { startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
        }

        section("אופציונלי")

        step(null, "השתקת התראות במצב דמי",
            if (nm.isNotificationPolicyAccessGranted) "מאושר. במצב דמי הטלפון עובר ל\"נא לא להפריע\" כדי שהתראות אמיתיות לא יקפצו."
            else "בלי זה התראות אמיתיות (וואטסאפ וכו') עלולות לקפוץ על מסך הדמי.",
            nm.isNotificationPolicyAccessGranted, "אשר") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }

        val callOk = checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        step(null, "חיוג ממסך הדמי", if (callOk) "מאושר. אפשר להתקשר מהחייגן המדומה בלי שיוצג יומן השיחות האמיתי." else "מאפשר שיחה אמיתית (למשל חירום) מתוך מסך הדמי.",
            callOk, "אשר") {
            requestPermissions(arrayOf(android.Manifest.permission.CALL_PHONE), 1)
        }

        step(null, "טפט למסך הדמי ולמסך הנעילה",
            if (prefs.wallFile.exists()) "נבחר. כדאי לבחור את הטפט של הטלפון האמיתי." else "כדאי לבחור את אותו הטפט של הטלפון כדי שייראה זהה.",
            if (prefs.wallFile.exists()) true else null, "בחר") {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 2)
        }

        section("הפעלה")

        val ready = prefs.ready && GuardService.running && homeIsUs
        val sw = CheckBox(this).apply {
            text = "נעילה פעילה"
            textSize = 18f
            setTextColor(Color.WHITE)
            isChecked = prefs.enabled
            setOnCheckedChangeListener { b, on ->
                if (on && !prefs.ready) { b.isChecked = false; toast("קודם הגדר את שני הקודים"); return@setOnCheckedChangeListener }
                prefs.enabled = on
                if (!on) { prefs.mode = Prefs.Mode.REAL; prefs.leaveDecoyQuiet() }
                build()
            }
        }
        list.addView(sw, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        if (prefs.enabled && !ready) list.addView(text("⚠ הנעילה מסומנת כפעילה, אבל לא כל השלבים 1–4 הושלמו.", 13f, warn, gravity = Gravity.START))

        list.addView(button("נסה עכשיו – נעל את המסך", accent) {
            val s = GuardService.instance
            when {
                !prefs.enabled -> toast("הפעל קודם את הנעילה")
                s == null -> toast("שירות הנגישות לא פעיל")
                else -> s.lock()
            }
        }, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(14) })

        list.addView(text(
            "חשוב לדעת:\n" +
            "• ההגנה היא שכבה של האפליקציה ולא הצפנה של המכשיר. מי שמכיר אנדרואיד יכול לעקוף אותה (Safe Mode, חיבור למחשב).\n" +
            "• אם שכחת את ה-PIN: הפעלה מחדש במצב בטוח מבטלת את השירות, ואז אפשר להיכנס לכאן ולשנות.\n" +
            "• לחיזוק: שים את המידע הרגיש בתיקייה המאובטחת של סמסונג (Secure Folder) עם סיסמה נפרדת.",
            13f, 0x99FFFFFF.toInt(), gravity = Gravity.START).apply { setPadding(0, dp(24), 0, 0); setLineSpacing(0f, 1.25f) })
    }

    // ---------------------------------------------------------------- pieces

    private fun section(t: String) {
        list.addView(text(t, 15f, 0x88FFFFFF.toInt(), bold = true, gravity = Gravity.START).apply { setPadding(dp(4), dp(18), 0, dp(8)) })
    }

    /** done: true = ✓, false = pending, null = informational */
    private fun step(n: Int?, title: String, sub: String, done: Boolean?, action: String, onClick: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(card, dp(16).toFloat())
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val badge = text(if (done == true) "✓" else n?.toString() ?: "•", 15f, Color.WHITE, bold = true).apply {
            background = oval(when (done) { true -> ok; false -> accent; null -> 0xFF4A5468.toInt() })
        }
        row.addView(badge, LinearLayout.LayoutParams(dp(30), dp(30)))
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(12), 0) }
        texts.addView(text(title, 16f, bold = true, gravity = Gravity.START))
        texts.addView(text(sub, 13f, 0xAAFFFFFF.toInt(), gravity = Gravity.START))
        row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(action, if (done == true) 0xFF2A3447.toInt() else accent, onClick), LinearLayout.LayoutParams(-2, dp(40)))
        list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }

    private fun button(t: String, color: Int, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = rounded(color, dp(12).toFloat())
        setPadding(dp(16), 0, dp(16), 0)
        setOnClickListener { onClick() }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun pinField(h: String) = EditText(this).apply {
        hint = h
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        textSize = 20f
        gravity = Gravity.CENTER
    }

    private fun askPin(which: String) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0) }
        val a = pinField("PIN חדש (4–12 ספרות)")
        val b = pinField("שוב, לאימות")
        box.addView(a); box.addView(b)
        val title = if (which == "real") "PIN אמיתי" else "PIN דמי"
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("שמור") { _, _ ->
                val p = a.text.toString()
                when {
                    p.length !in 4..12 -> toast("ה-PIN צריך להיות באורך 4–12 ספרות")
                    p != b.text.toString() -> toast("הקודים לא תואמים")
                    prefs.sameAsOther(which, p) -> toast("ה-PIN האמיתי וה-PIN הדמי חייבים להיות שונים")
                    else -> {
                        if (which == "real") prefs.setRealPin(p) else prefs.setDecoyPin(p)
                        toast("נשמר")
                        build()
                    }
                }
            }
            .setNegativeButton("ביטול", null)
            .show()
    }

    private fun pickLauncher() {
        val apps = prefs.homeApps()
        if (apps.isEmpty()) { toast("לא נמצאה אפליקציית בית אחרת"); return }
        AlertDialog.Builder(this)
            .setTitle("מסך הבית האמיתי")
            .setItems(apps.map { it.second }.toTypedArray()) { _, i -> prefs.realLauncher = apps[i].first; build() }
            .show()
    }

    private fun isDefaultHome(): Boolean {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val r = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
        return r?.activityInfo?.packageName == packageName
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 2 && resultCode == RESULT_OK) {
            val uri = data?.data ?: return
            runCatching {
                contentResolver.openInputStream(uri)!!.use { inp -> prefs.wallFile.outputStream().use { inp.copyTo(it) } }
                toast("הטפט נשמר")
            }.onFailure { toast("לא ניתן לטעון את התמונה") }
            build()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        build()
    }
}
