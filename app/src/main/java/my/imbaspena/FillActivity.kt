package my.imbaspena
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import java.io.File
import kotlin.math.hypot

sealed class Item { abstract fun draw(c: Canvas) }
class Ink(val pts: List<PointF>, val color: Int, val width: Float) : Item() {
    override fun draw(c: Canvas) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).also { it.color = color; it.strokeWidth = width; it.style = Paint.Style.STROKE
            it.strokeCap = Paint.Cap.ROUND; it.strokeJoin = Paint.Join.ROUND }
        val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.forEach { lineTo(it.x + .1f, it.y) } }
        c.drawPath(path, p)
    }
}
/** Teks atau tandatangan yang boleh digerakkan dan diubah saiz. */
data class Box(val x: Float, val y: Float, val h: Float, val text: String?, val img: Bitmap?, val color: Int) : Item() {
    private fun paint() = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).also { it.color = color; it.textSize = h }
    fun rect() = RectF(x, y, x + if (img != null) h * img.width / img.height else paint().measureText(text ?: ""), y + h)
    override fun draw(c: Canvas) {
        if (img != null) c.drawBitmap(img, null, rect(), paint()) else c.drawText(text ?: "", x, y + h * .8f, paint())
    }
}

enum class Mode { TULIS, TEKS, PADAM, GERAK }

class DrawView(c: Context) : View(c) {
    var page: Bitmap? = null
        set(v) { field = v; sel = -1; fit(); invalidate() }
    var items = mutableListOf<Item>()
    var history = mutableListOf<List<Item>>()
    var mode = Mode.TULIS
    var color = Color.BLUE
    var size = 3f
    var sel = -1
    var locked = false
    var changed = false
    private val m = Matrix()
    private var fitScale = 1f
    private var cur = mutableListOf<PointF>()
    private var multi = false
    private var drag = 0 // 1 = gerak kotak, 2 = ubah saiz, 3 = gerak halaman
    private var lx = 0f; private var ly = 0f; private var span = 0f

    private fun scale() = FloatArray(9).also { m.getValues(it) }[Matrix.MSCALE_X]
    fun fit() {
        val b = page ?: return
        if (width == 0) return
        m.setRectToRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER)
        fitScale = scale(); invalidate()
    }
    fun zoom(f: Float, x: Float = width / 2f, y: Float = height / 2f) {
        val k = (scale() * f).coerceIn(fitScale, fitScale * 8) / scale()
        m.postScale(k, k, x, y); invalidate()
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = fit()
    private fun toPage(x: Float, y: Float): PointF {
        val p = floatArrayOf(x, y); Matrix().also { m.invert(it) }.mapPoints(p)
        return PointF(p[0], p[1])
    }
    fun save() { history.add(items.toList()); changed = true }
    fun undo() { history.removeLastOrNull()?.let { items.clear(); items.addAll(it); sel = -1; invalidate() } }
    fun selected() = items.getOrNull(sel) as? Box
    fun update(f: (Box) -> Box) { val b = selected() ?: return; save(); items[sel] = f(b); invalidate() }
    fun add(text: String?, img: Bitmap?, h: Float) {
        val c = toPage(width / 2f, height / 2f)
        var b = Box(c.x, c.y - h / 2, h, text, img, color)
        b = b.copy(x = c.x - b.rect().width() / 2)
        save(); items.add(b); sel = items.lastIndex; mode = Mode.TEKS; invalidate()
    }

    override fun onDraw(c: Canvas) {
        c.concat(m)
        page?.let { c.drawBitmap(it, 0f, 0f, null) }
        items.forEach { it.draw(c) }
        if (cur.isNotEmpty()) Ink(cur, color, size).draw(c)
        if (mode == Mode.TEKS) selected()?.rect()?.let {
            val p = Paint().apply { this.color = 0xFF00A854.toInt(); style = Paint.Style.STROKE; strokeWidth = 3f / scale() }
            c.drawRect(it, p); p.style = Paint.Style.FILL; c.drawCircle(it.right, it.bottom, 24f / scale(), p)
        }
    }

    private fun erase(p: PointF) {
        val r = 36f / scale()
        fun near(a: PointF) = hypot(a.x - p.x, a.y - p.y) < r
        val out = mutableListOf<Item>()
        items.forEach { it2 -> when (it2) {
            is Box -> if (!it2.rect().contains(p.x, p.y)) out.add(it2)
            is Ink -> {
                // isi titik antara supaya garisan panjang boleh dipotong
                val dense = mutableListOf(it2.pts[0])
                it2.pts.zipWithNext { a, b ->
                    val n = (hypot(b.x - a.x, b.y - a.y) / 4).toInt() + 1
                    for (i in 1..n) dense.add(PointF(a.x + (b.x - a.x) * i / n, a.y + (b.y - a.y) * i / n))
                }
                if (dense.none { near(it) }) out.add(it2) else {
                    var part = mutableListOf<PointF>()
                    (dense + p).forEach { q ->
                        if (near(q)) { if (part.size > 1) out.add(Ink(part, it2.color, it2.width)); part = mutableListOf() }
                        else part.add(q)
                    }
                }
            }
        } }
        items.clear(); items.addAll(out); sel = -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.pointerCount > 1 && !locked) {
            // dua jari sentiasa zum/gerak, tiada garisan dibuat
            multi = true; cur.clear(); drag = 0
            val x = (e.getX(0) + e.getX(1)) / 2; val y = (e.getY(0) + e.getY(1)) / 2
            val d = hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1))
            if (e.actionMasked == MotionEvent.ACTION_MOVE && span > 0) { m.postTranslate(x - lx, y - ly); zoom(d / span, x, y) }
            lx = x; ly = y; span = if (e.actionMasked == MotionEvent.ACTION_POINTER_UP) 0f else d
            invalidate(); return true
        }
        val p = toPage(e.x, e.y)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                multi = false; span = 0f; lx = e.x; ly = e.y
                when (mode) {
                    Mode.TULIS -> cur = mutableListOf(p)
                    Mode.PADAM -> { save(); erase(p) }
                    Mode.GERAK -> drag = 3
                    Mode.TEKS -> {
                        val r = selected()?.rect()
                        if (r != null && hypot(p.x - r.right, p.y - r.bottom) < 56f / scale()) drag = 2
                        else {
                            sel = items.indexOfLast { it is Box && RectF(it.rect()).apply { inset(-12f, -12f) }.contains(p.x, p.y) }
                            drag = if (sel >= 0) 1 else 3
                        }
                        if (drag != 3) save()
                    }
                }
            }
            MotionEvent.ACTION_MOVE -> if (!multi) {
                val a = toPage(lx, ly); val b = selected()
                when {
                    drag == 3 -> m.postTranslate(e.x - lx, e.y - ly)
                    drag == 1 && b != null -> items[sel] = b.copy(x = b.x + p.x - a.x, y = b.y + p.y - a.y)
                    drag == 2 && b != null -> items[sel] = b.copy(h = (b.h + p.y - a.y).coerceIn(10f, 600f))
                    mode == Mode.TULIS && cur.isNotEmpty() -> cur.add(p)
                    mode == Mode.PADAM -> erase(p)
                }
                lx = e.x; ly = e.y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (cur.isNotEmpty() && !multi) { save(); items.add(Ink(cur.toList(), color, size)) }
                cur.clear(); drag = 0
            }
        }
        invalidate(); return true
    }
}

class FillActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val file = File(intent.getStringExtra("f")!!)
        val pdf = open(file)
        val all = HashMap<Int, MutableList<Item>>()
        val past = HashMap<Int, MutableList<List<Item>>>()
        var i = 0
        val view = DrawView(this)
        val label = TextView(this).apply { setTextColor(-1); gravity = Gravity.CENTER }
        fun show() {
            view.items = all.getOrPut(i) { mutableListOf() }
            view.history = past.getOrPut(i) { mutableListOf() }
            view.page = pdf.bitmap(i)
            label.text = "${i + 1}/${pdf.pageCount}"
        }
        fun row() = LinearLayout(this)
        fun LinearLayout.button(t: String, f: () -> Unit): Button {
            val b = btn(t, f); b.minWidth = 0; b.minimumWidth = 0
            addView(b, LinearLayout.LayoutParams(-2, dp(48)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            return b
        }
        val top = row(); val modes = row(); val tools = row()
        val tabs = HashMap<Mode, Button>()
        val names = arrayOf("Hitam", "Biru", "Merah", "Hijau")
        val inks = intArrayOf(Color.BLACK, Color.BLUE, Color.RED, 0xFF00893E.toInt())
        var ink = 1
        var panel: () -> Unit = {}
        fun setMode(x: Mode) {
            view.mode = x
            tabs.forEach { (k, b) -> b.background = round(if (k == x) GREEN else CARD); b.setTextColor(if (k == x) Color.BLACK else Color.WHITE) }
            panel(); view.invalidate()
        }
        fun pickColor() {
            val items = Array<CharSequence>(4) { android.text.SpannableString("⬤  " + names[it]).apply {
                setSpan(android.text.style.ForegroundColorSpan(inks[it]), 0, 1, 0) } }
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Warna").setItems(items) { _, k ->
                ink = k; view.color = inks[k]; view.update { it.copy(color = inks[k]) }; panel()
            }.show()
        }
        fun typeText(old: Box? = null) {
            val e = EditText(this).apply { hint = "Taip jawapan"; setText(old?.text ?: "") }
            AlertDialog.Builder(this).setTitle("Teks").setView(e).setPositiveButton("OK") { _, _ ->
                val t = e.text.toString()
                if (t.isNotBlank()) {
                    if (old != null) view.update { it.copy(text = t) } else view.add(t, null, view.page!!.width / 45f)
                    setMode(Mode.TEKS)
                }
            }.setNegativeButton("Batal", null).show()
        }
        val sigFile = File(filesDir, "tandatangan.png")
        fun place(b: Bitmap) { view.add(null, b, view.page!!.width / 9f); setMode(Mode.TEKS) }
        fun newSig() {
            val pad = DrawView(this).apply { locked = true; size = 8f; color = Color.BLACK
                page = Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) } }
            val wrap = FrameLayout(this).apply { addView(pad, FrameLayout.LayoutParams(-1, dp(180))) }
            AlertDialog.Builder(this).setTitle("Lukis tandatangan").setView(wrap).setPositiveButton("Guna") { _, _ ->
                val b = Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888)
                val c = Canvas(b); pad.items.forEach { it.draw(c) }
                sigFile.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                place(b)
            }.show()
        }
        fun nudge(dx: Int, dy: Int) = view.update { it.copy(x = it.x + dx * 3, y = it.y + dy * 3) }
        panel = {
            tools.removeAllViews()
            fun colorButton() = tools.button("● ${names[ink]}") { pickColor() }.also { it.background = round(inks[ink]); it.setTextColor(Color.WHITE) }
            when (view.mode) {
                Mode.TULIS -> {
                    colorButton()
                    tools.button("Tebal: ${view.size}") { view.size = if (view.size >= 6f) 1.5f else view.size * 2; panel() }
                    tools.button("✒️ Tandatangan") { if (sigFile.exists()) place(BitmapFactory.decodeFile(sigFile.path)) else newSig() }
                        .setOnLongClickListener { newSig(); true }
                }
                Mode.TEKS -> {
                    tools.button("＋ Teks") { typeText() }
                    tools.button("A−") { view.update { it.copy(h = it.h * .9f) } }
                    tools.button("A+") { view.update { it.copy(h = it.h * 1.1f) } }
                    tools.button("←") { nudge(-1, 0) }; tools.button("→") { nudge(1, 0) }
                    tools.button("↑") { nudge(0, -1) }; tools.button("↓") { nudge(0, 1) }
                    tools.button("✏️ Edit") { view.selected()?.let { if (it.text != null) typeText(it) } }
                    colorButton()
                    tools.button("🗑️") { if (view.selected() != null) { view.save(); view.items.removeAt(view.sel); view.sel = -1; view.invalidate() } }
                }
                Mode.PADAM -> tools.addView(TextView(this).apply { text = "Leret pada tulisan untuk memadam"; setTextColor(-1); setPadding(dp(12), dp(14), 0, dp(14)) })
                Mode.GERAK -> {
                    tools.button("Zum ＋") { view.zoom(1.4f) }
                    tools.button("Zum −") { view.zoom(1 / 1.4f) }
                    tools.button("Muat skrin") { view.fit() }
                }
            }
        }
        top.button("◀") { if (i > 0) { i--; show() } }
        top.addView(label, LinearLayout.LayoutParams(0, -1, 1f))
        top.button("▶") { if (i < pdf.pageCount - 1) { i++; show() } }
        top.button("↶ Undur") { view.undo() }
        top.button("💾 Simpan") {
            export(listOf(file), File(filesDir, "Diisi_${System.currentTimeMillis()}.pdf")) { n, c -> all[n]?.forEach { it.draw(c) } }
            view.changed = false
            Toast.makeText(this, "Disimpan sebagai salinan baharu", Toast.LENGTH_SHORT).show()
        }
        for ((mode, t) in listOf(Mode.TULIS to "✍️ Tulis", Mode.TEKS to "⌨️ Teks", Mode.PADAM to "🧽 Padam", Mode.GERAK to "✋ Gerak")) {
            val b = modes.button(t) { setMode(mode) }
            b.layoutParams = LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(2), 0, dp(2), 0) }
            tabs[mode] = b
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        root.addView(top)
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(HorizontalScrollView(this).apply { addView(tools) })
        root.addView(modes)
        setContentView(root)
        show()
        val typing = intent.getBooleanExtra("taip", false)
        setMode(if (typing) Mode.TEKS else Mode.TULIS)
        if (typing) view.post { typeText() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!view.changed) finish() else AlertDialog.Builder(this@FillActivity)
                    .setMessage("Keluar tanpa simpan?")
                    .setPositiveButton("Keluar") { _, _ -> finish() }
                    .setNegativeButton("Batal", null).show()
            }
        })
    }
}
