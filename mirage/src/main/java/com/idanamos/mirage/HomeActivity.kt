package com.idanamos.mirage

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.view.inputmethod.EditorInfo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Registered as the phone's home app.
 *  REAL mode  -> immediately hands off to the real launcher (One UI Home).
 *  DECOY mode -> a home screen that looks like a phone but has nothing of the real phone behind it.
 */
class HomeActivity : Activity() {

    private lateinit var prefs: Prefs
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private lateinit var content: FrameLayout
    private var openApp: String? = null
    private var homeClock: TextView? = null
    private var homeDate: TextView? = null
    private var web: WebView? = null

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            homeClock?.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(now)
            homeDate?.text = SimpleDateFormat("EEE, d בMMM", Locale("he")).format(now)
            main.postDelayed(this, 5000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        window.setDecorFitsSystemWindows(false)

        root = FrameLayout(this)
        val bg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)
        loadWallpaper(bg)
    }

    private fun loadWallpaper(bg: ImageView) {
        val m = resources.displayMetrics
        val b = prefs.wallpaper(m.widthPixels, m.heightPixels)
        if (b != null) bg.setImageDrawable(BitmapDrawable(resources, b)) else bg.setImageDrawable(defaultWall())
    }

    override fun onResume() {
        super.onResume()
        if (prefs.mode == Prefs.Mode.REAL || !prefs.enabled || !prefs.ready) {
            val real = prefs.realLauncherIntent()
            if (real != null) {
                startActivity(real)
                overridePendingTransition(0, 0)
            } else {
                startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return
        }
        showHome()
        main.post(tick)
    }

    override fun onPause() {
        main.removeCallbacks(tick)
        super.onPause()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // home pressed while a fake app is open -> back to the fake home
        if (prefs.mode == Prefs.Mode.DECOY) showHome()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (openApp != null) showHome()
        // on the home screen back does nothing, like a real launcher
    }

    // ------------------------------------------------------------------ home

    private data class App(val id: String, val name: String, val glyph: String, val color: Int)

    private val apps = listOf(
        App("phone", "טלפון", "☎", 0xFF2FB36B.toInt()),
        App("messages", "הודעות", "✉", 0xFF3E7BF5.toInt()),
        App("contacts", "אנשי קשר", "👤", 0xFFF08A24.toInt()),
        App("gallery", "גלריה", "✿", 0xFFE8456E.toInt()),
        App("camera", "מצלמה", "◉", 0xFFE04848.toInt()),
        App("browser", "אינטרנט", "◍", 0xFF6A5AE0.toInt()),
        App("calculator", "מחשבון", "±", 0xFF27A59B.toInt()),
        App("clock", "שעון", "◷", 0xFF2D4C8C.toInt()),
        App("calendar", "יומן", "▦", 0xFF2F8AE0.toInt()),
        App("notes", "Notes", "✎", 0xFFF2B233.toInt()),
        App("files", "הקבצים שלי", "▤", 0xFFF29B33.toInt()),
        App("settings", "הגדרות", "⚙", 0xFF6B7380.toInt()),
    )
    private val dock = listOf("phone", "messages", "browser", "camera")

    private fun showHome() {
        openApp = null
        web?.destroy(); web = null
        content.removeAllViews()
        content.setBackgroundColor(Color.TRANSPARENT)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(56), dp(18), dp(28))
        }

        // clock widget
        homeClock = text("", 58f, bold = false, gravity = Gravity.START)
        homeDate = text("", 16f, 0xEEFFFFFF.toInt(), gravity = Gravity.START)
        col.addView(homeClock)
        col.addView(homeDate)

        // search bar
        val search = text("🔍  חיפוש", 15f, 0xCCFFFFFF.toInt(), gravity = Gravity.CENTER_VERTICAL or Gravity.START).apply {
            background = rounded(0x33FFFFFF, dp(24).toFloat())
            setPadding(dp(18), 0, dp(18), 0)
            setOnClickListener { open("browser") }
        }
        col.addView(search, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(22) })

        col.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))

        val cols = if (resources.configuration.screenWidthDp > 600) 6 else 4
        val grid = GridLayout(this).apply { columnCount = cols }
        apps.filter { it.id !in dock }.forEach { grid.addView(icon(it), cellLp()) }
        col.addView(grid, LinearLayout.LayoutParams(-1, -2))

        // page indicator
        col.addView(View(this).apply { background = oval(Color.WHITE) },
            LinearLayout.LayoutParams(dp(6), dp(6)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(14); bottomMargin = dp(14) })

        val dockRow = GridLayout(this).apply {
            columnCount = dock.size
            background = rounded(0x22FFFFFF, dp(28).toFloat())
            setPadding(0, dp(10), 0, dp(4))
        }
        dock.forEach { id -> dockRow.addView(icon(apps.first { it.id == id }, label = false), cellLp()) }
        col.addView(dockRow, LinearLayout.LayoutParams(-1, -2))

        content.addView(col, FrameLayout.LayoutParams(-1, -1))
        main.removeCallbacks(tick); main.post(tick)
    }

    private fun cellLp() = GridLayout.LayoutParams(
        GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)
    ).apply { width = 0; bottomMargin = dp(16) }

    private fun icon(a: App, label: Boolean = true): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val ic = text(a.glyph, 26f).apply { background = rounded(a.color, dp(18).toFloat()) }
        box.addView(ic, LinearLayout.LayoutParams(dp(56), dp(56)))
        if (label) box.addView(text(a.name, 12f).apply {
            setShadowLayer(4f, 0f, 1f, 0x99000000.toInt()); maxLines = 1
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(5) })
        box.setOnClickListener { open(a.id) }
        return box
    }

    // ------------------------------------------------------------------ fake apps

    private fun open(id: String) {
        openApp = id
        content.removeAllViews()
        content.setBackgroundColor(Color.WHITE)
        val v = when (id) {
            "phone" -> phoneApp()
            "browser" -> browserApp()
            "calculator" -> calculatorApp()
            "clock" -> clockApp()
            "calendar" -> calendarApp()
            "settings" -> settingsApp()
            "messages" -> empty("הודעות", "✉", "אין הודעות")
            "contacts" -> empty("אנשי קשר", "👤", "אין אנשי קשר")
            "gallery" -> empty("גלריה", "✿", "אין תמונות או סרטונים")
            "camera" -> empty("מצלמה", "◉", "המצלמה אינה זמינה כרגע. נסה שוב מאוחר יותר.", dark = true)
            "notes" -> empty("Notes", "✎", "אין הערות")
            "files" -> empty("הקבצים שלי", "▤", "אין קבצים אחרונים")
            else -> empty("", "", "")
        }
        content.addView(v, FrameLayout.LayoutParams(-1, -1))
    }

    private fun page(title: String, dark: Boolean = false): Pair<LinearLayout, LinearLayout> {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(if (dark) Color.BLACK else 0xFFF6F6F8.toInt())
            setPadding(0, dp(40), 0, 0)
        }
        val fg = if (dark) Color.WHITE else 0xFF111111.toInt()
        val head = text(title, 30f, fg, bold = true, gravity = Gravity.START).apply {
            setPadding(dp(24), dp(40), dp(24), dp(24))
        }
        outer.addView(head)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        outer.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        return outer to body
    }

    private fun empty(title: String, glyph: String, msg: String, dark: Boolean = false): View {
        val (outer, body) = page(title, dark)
        body.gravity = Gravity.CENTER
        val c = if (dark) 0x99FFFFFF.toInt() else 0xFF8A8A8E.toInt()
        body.addView(text(glyph, 54f, c))
        body.addView(text(msg, 16f, c).apply { setPadding(dp(30), dp(12), dp(30), dp(80)) })
        return outer
    }

    private fun phoneApp(): View {
        val (outer, body) = page("טלפון")
        body.gravity = Gravity.CENTER_HORIZONTAL
        val number = text("", 34f, 0xFF111111.toInt())
        body.addView(number, LinearLayout.LayoutParams(-1, dp(70)))
        body.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#")
        val grid = GridLayout(this).apply { columnCount = 3; layoutDirection = View.LAYOUT_DIRECTION_LTR }
        keys.forEach { k ->
            grid.addView(text(k, 30f, 0xFF111111.toInt()).apply {
                setOnClickListener { it.haptic(); number.append(k) }
                if (k == "0") setOnLongClickListener { number.append("+"); true }
            }, GridLayout.LayoutParams().apply { width = dp(96); height = dp(72) })
        }
        body.addView(grid)
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER; layoutDirection = View.LAYOUT_DIRECTION_LTR }
        row.addView(View(this), LinearLayout.LayoutParams(dp(72), 1))
        row.addView(text("☎", 28f).apply {
            background = oval(0xFF2FB36B.toInt())
            setOnClickListener { call(number.text.toString()) }
        }, LinearLayout.LayoutParams(dp(72), dp(72)).apply { marginStart = dp(24); marginEnd = dp(24) })
        row.addView(text("⌫", 24f, 0xFF555555.toInt()).apply {
            setOnClickListener { val t = number.text; if (t.isNotEmpty()) number.text = t.subSequence(0, t.length - 1) }
            setOnLongClickListener { number.text = ""; true }
        }, LinearLayout.LayoutParams(dp(72), dp(72)))
        body.addView(row, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8); bottomMargin = dp(40) })
        return outer
    }

    /** Real call (so the phone still works in an emergency) without exposing the real call log. */
    private fun call(n: String) {
        if (n.isBlank()) return
        if (checkSelfPermission(android.Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            runCatching { startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + Uri.encode(n)))) }
        } else Toast.makeText(this, "לא ניתן להתקשר כעת", Toast.LENGTH_SHORT).show()
    }

    private fun browserApp(): View {
        val (outer, body) = page("אינטרנט")
        val url = EditText(this).apply {
            hint = "חיפוש או כתובת"
            textSize = 16f
            setSingleLine()
            imeOptions = EditorInfo.IME_ACTION_GO
            background = rounded(0xFFE9E9EE.toInt(), dp(22).toFloat())
            setPadding(dp(16), 0, dp(16), 0)
        }
        body.addView(url, LinearLayout.LayoutParams(-1, dp(46)).apply { marginStart = dp(14); marginEnd = dp(14); bottomMargin = dp(8) })
        val w = WebView(this)
        web = w
        CookieManager.getInstance().setAcceptCookie(false)
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = false
        w.webViewClient = WebViewClient()
        w.loadUrl("https://www.google.com")
        url.setOnEditorActionListener { _, _, _ ->
            val q = url.text.toString().trim()
            val u = if (q.contains(".") && !q.contains(" ")) (if (q.startsWith("http")) q else "https://$q")
            else "https://www.google.com/search?q=" + Uri.encode(q)
            w.loadUrl(u); true
        }
        body.addView(w, LinearLayout.LayoutParams(-1, 0, 1f))
        return outer
    }

    private fun calculatorApp(): View {
        val (outer, body) = page("מחשבון")
        val disp = text("0", 44f, 0xFF111111.toInt(), gravity = Gravity.END or Gravity.BOTTOM).apply { setPadding(dp(24), 0, dp(24), dp(16)) }
        body.addView(disp, LinearLayout.LayoutParams(-1, 0, 1f))
        var acc: Double? = null
        var op: Char? = null
        var cur = ""
        fun fmt(d: Double) = if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) < 1e15) d.toLong().toString() else "%.8g".format(d).trimEnd('0').trimEnd('.')
        fun compute() {
            val x = cur.toDoubleOrNull() ?: return
            acc = when (op) { '+' -> acc!! + x; '−' -> acc!! - x; '×' -> acc!! * x; '÷' -> acc!! / x; else -> x }
        }
        val keys = listOf("C", "⌫", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "±", "0", ".", "=")
        val grid = GridLayout(this).apply { columnCount = 4; layoutDirection = View.LAYOUT_DIRECTION_LTR; setPadding(dp(8), 0, dp(8), dp(30)) }
        keys.forEach { k ->
            val opKey = k in listOf("÷", "×", "−", "+", "=")
            grid.addView(text(k, 26f, if (opKey) Color.WHITE else 0xFF111111.toInt()).apply {
                background = oval(if (k == "=") 0xFF2FB36B.toInt() else if (opKey) 0xFF5C6BC0.toInt() else 0xFFE6E6EB.toInt())
                setOnClickListener {
                    when (k) {
                        "C" -> { acc = null; op = null; cur = ""; disp.text = "0" }
                        "⌫" -> { cur = cur.dropLast(1); disp.text = cur.ifEmpty { "0" } }
                        "±" -> { cur = if (cur.startsWith("-")) cur.drop(1) else "-$cur"; disp.text = cur }
                        "%" -> { cur.toDoubleOrNull()?.let { cur = fmt(it / 100); disp.text = cur } }
                        "=" -> { if (op != null) { compute(); op = null; cur = ""; disp.text = fmt(acc!!) } }
                        "+", "−", "×", "÷" -> { if (cur.isNotEmpty()) { if (acc == null || op == null) acc = cur.toDouble() else compute() }; op = k[0]; cur = ""; acc?.let { disp.text = fmt(it) } }
                        else -> { if (k == "." && cur.contains(".")) return@setOnClickListener; if (op == null && cur.isEmpty()) acc = null; cur += k; disp.text = cur }
                    }
                }
            }, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f)).apply {
                width = 0; height = dp(74); setMargins(dp(6), dp(6), dp(6), dp(6))
            })
        }
        body.addView(grid)
        return outer
    }

    private fun clockApp(): View {
        val (outer, body) = page("שעון")
        body.gravity = Gravity.CENTER
        val t = text("", 64f, 0xFF111111.toInt())
        val d = text("", 18f, 0xFF666666.toInt())
        body.addView(t); body.addView(d)
        body.addView(text("אין התראות", 15f, 0xFF8A8A8E.toInt()).apply { setPadding(0, dp(40), 0, dp(80)) })
        val r = object : Runnable {
            override fun run() {
                if (openApp != "clock") return
                val now = Date()
                t.text = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(now)
                d.text = SimpleDateFormat("EEEE, d בMMMM yyyy", Locale("he")).format(now)
                main.postDelayed(this, 1000)
            }
        }
        main.post(r)
        return outer
    }

    private fun calendarApp(): View {
        val (outer, body) = page(SimpleDateFormat("MMMM yyyy", Locale("he")).format(Date()))
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val firstDow = cal.get(Calendar.DAY_OF_WEEK) - 1
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val grid = GridLayout(this).apply { columnCount = 7; setPadding(dp(8), 0, dp(8), 0) }
        fun cell(s: String, c: Int, hl: Boolean = false) = text(s, 15f, if (hl) Color.WHITE else c).apply {
            if (hl) background = oval(0xFF2F8AE0.toInt())
        }
        listOf("א", "ב", "ג", "ד", "ה", "ו", "ש").forEach {
            grid.addView(cell(it, 0xFF8A8A8E.toInt()), calLp())
        }
        repeat(firstDow) { grid.addView(cell("", 0), calLp()) }
        for (i in 1..days) grid.addView(cell("$i", 0xFF111111.toInt(), i == today), calLp())
        body.addView(grid)
        body.addView(text("אין אירועים", 15f, 0xFF8A8A8E.toInt()).apply { setPadding(0, dp(40), 0, 0) })
        return outer
    }

    private fun calLp() = GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
        .apply { width = 0; height = dp(46) }

    private fun settingsApp(): View {
        val (outer, body) = page("הגדרות")
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, dp(14), dp(30)) }
        val groups = listOf(
            listOf("חיבורים" to "Wi-Fi • Bluetooth • מצב טיסה", "התקנים מחוברים" to "Quick Share • Android Auto"),
            listOf("מצבים ושגרות" to "מצבים • שגרות", "צלילים ורטט" to "מצב צליל • רינגטון", "הודעות" to "סרגל מצב • נא לא להפריע"),
            listOf("תצוגה" to "בהירות • הגנה על העיניים • סרגל ניווט", "טפט וסגנון" to "טפטים • ערכת צבעים", "ערכות נושא" to "ערכות נושא • רקעים • סמלים"),
            listOf("מסך הבית" to "פריסה • תגיות סמלי אפליקציות", "מסך נעילה" to "סוג נעילת מסך • Always On Display"),
            listOf("טיפול בסוללה ובמכשיר" to "אחסון • זיכרון • הגנה על המכשיר", "אפליקציות" to "אפליקציות ברירת מחדל • הגדרות אפליקציה"),
            listOf("ניהול כללי" to "שפה ומקלדת • תאריך ושעה", "נגישות" to "TalkBack • שמיעה • תפעול", "עדכון תוכנה" to "הורדה והתקנה", "אודות הטלפון" to "מצב • מידע משפטי • שם הטלפון"),
        )
        for (g in groups) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(Color.WHITE, dp(22).toFloat())
                setPadding(dp(20), dp(8), dp(20), dp(8))
            }
            for ((t, s) in g) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(12), 0, dp(12))
                    setOnClickListener { Toast.makeText(this@HomeActivity, "לא זמין כרגע", Toast.LENGTH_SHORT).show() }
                }
                row.addView(text(t, 17f, 0xFF111111.toInt(), gravity = Gravity.START))
                row.addView(text(s, 13f, 0xFF7A7A80.toInt(), gravity = Gravity.START))
                card.addView(row)
            }
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        }
        scroll.addView(list)
        body.addView(scroll, LinearLayout.LayoutParams(-1, -1))
        return outer
    }
}
