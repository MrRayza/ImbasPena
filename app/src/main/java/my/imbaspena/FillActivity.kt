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

class Stroke(val path: Path, val paint: Paint, val img: Bitmap? = null, val at: RectF? = null) {
    fun draw(c: Canvas) { if (img != null && at != null) c.drawBitmap(img, null, at, paint) else c.drawPath(path, paint) }
}

class DrawView(c: Context) : View(c) {
    var page: Bitmap? = null
        set(v) { field = v; fit(); invalidate() }
    var strokes = mutableListOf<Stroke>()
    var color = Color.BLUE
    var size = 3f
    var changed = false
    var stamp: Bitmap? = null
    var stampW = 0f
    private val m = Matrix()
    private var cur: Stroke? = null
    private var fx = 0f; private var fy = 0f
    private val zoom = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            m.postScale(d.scaleFactor, d.scaleFactor, d.focusX, d.focusY); return true
        }
    })
    private fun fit() {
        val b = page ?: return
        if (width == 0) return
        m.setRectToRect(RectF(0f, 0f, b.width.toFloat(), b.height.toFloat()),
            RectF(0f, 0f, width.toFloat(), height.toFloat()), Matrix.ScaleToFit.CENTER)
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = fit()
    override fun onDraw(c: Canvas) {
        c.concat(m)
        page?.let { c.drawBitmap(it, 0f, 0f, null) }
        strokes.forEach { it.draw(c) }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        zoom.onTouchEvent(e)
        val inv = Matrix().also { m.invert(it) }
        val p = floatArrayOf(e.x, e.y); inv.mapPoints(p)
        val sig = stamp
        if (sig != null) {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                val w = if (stampW > 0) stampW else (page?.width ?: 0) * .3f
                val h = w * sig.height / sig.width
                val r = RectF(p[0] - w / 2, p[1] - h / 2, p[0] + w / 2, p[1] + h / 2)
                strokes.add(Stroke(Path(), Paint(Paint.FILTER_BITMAP_FLAG), sig, r)); changed = true; invalidate()
            } else if (e.actionMasked == MotionEvent.ACTION_UP) stamp = null
            return true
        }
        if (e.pointerCount > 1) {
            // dua jari: zum dan gerak; batalkan garisan tidak sengaja
            cur?.let { strokes.remove(it) }; cur = null
            val x = (e.getX(0) + e.getX(1)) / 2; val y = (e.getY(0) + e.getY(1)) / 2
            if (e.actionMasked == MotionEvent.ACTION_MOVE) m.postTranslate(x - fx, y - fy)
            fx = x; fy = y
        } else when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pt = Paint(Paint.ANTI_ALIAS_FLAG).also {
                    it.color = color; it.strokeWidth = size; it.style = Paint.Style.STROKE
                    it.strokeCap = Paint.Cap.ROUND; it.strokeJoin = Paint.Join.ROUND
                }
                cur = Stroke(Path().apply { moveTo(p[0], p[1]); lineTo(p[0] + .1f, p[1]) }, pt).also { strokes.add(it) }
                changed = true
            }
            MotionEvent.ACTION_MOVE -> cur?.path?.lineTo(p[0], p[1])
            MotionEvent.ACTION_UP -> cur = null
        }
        invalidate()
        return true
    }
}

class FillActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val file = File(intent.getStringExtra("f")!!)
        val pdf = open(file)
        val all = HashMap<Int, MutableList<Stroke>>()
        var i = 0
        val view = DrawView(this)
        val label = TextView(this)
        fun show() {
            view.strokes = all.getOrPut(i) { mutableListOf() }
            view.page = pdf.bitmap(i)
            label.text = "Halaman ${i + 1}/${pdf.pageCount} (dua jari untuk zum)"
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true }
        val bar = LinearLayout(this)
        fun button(t: String, f: () -> Unit) = bar.addView(btn(t, f), LinearLayout.LayoutParams(-2, dp(52)).apply { setMargins(dp(4), dp(6), dp(4), dp(6)) })
        button("◀") { if (i > 0) { i--; show() } }
        button("▶") { if (i < pdf.pageCount - 1) { i++; show() } }
        button("Undur") { view.strokes.removeLastOrNull(); view.invalidate() }
        val names = arrayOf("Hitam", "Biru", "Merah", "Hijau")
        val inks = intArrayOf(Color.BLACK, Color.BLUE, Color.RED, 0xFF00893E.toInt())
        button("") {}
        val pen = bar.getChildAt(bar.childCount - 1) as Button
        fun showPen(k: Int) { view.color = inks[k]; view.stamp = null; pen.text = "● Pen ${names[k]}"; pen.setTextColor(Color.WHITE); pen.background = round(inks[k]) }
        pen.setOnClickListener {
            val items = Array<CharSequence>(4) { android.text.SpannableString("⬤  " + names[it]).apply {
                setSpan(android.text.style.ForegroundColorSpan(inks[it]), 0, 1, 0) } }
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Light_Dialog_Alert).setTitle("Warna pen").setItems(items) { _, k -> showPen(k) }.show()
        }
        showPen(1)
        fun typeText() {
            val e = EditText(this).apply { hint = "Taip jawapan" }
            fun place(div: Int) {
                val t = e.text.toString()
                if (t.isBlank()) return
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = view.color; textSize = 64f }
                val b = Bitmap.createBitmap(p.measureText(t).toInt() + 8, 84, Bitmap.Config.ARGB_8888)
                Canvas(b).drawText(t, 4f, 64f, p)
                view.stampW = b.width * (view.page!!.width / div.toFloat()) / 64f
                view.stamp = b
                Toast.makeText(this, "Ketik tempat untuk letak teks", Toast.LENGTH_SHORT).show()
            }
            AlertDialog.Builder(this).setTitle("Isi guna papan kekunci").setView(e)
                .setPositiveButton("Sederhana") { _, _ -> place(50) }
                .setNeutralButton("Kecil") { _, _ -> place(70) }
                .setNegativeButton("Besar") { _, _ -> place(34) }.show()
        }
        button("⌨️ Taip") { typeText() }
        button("Tebal") { view.size = if (view.size >= 6f) 1.5f else view.size * 2 }
        button("Simpan") {
            export(listOf(file), File(filesDir, "Diisi_${System.currentTimeMillis()}.pdf")) { n, c ->
                all[n]?.forEach { it.draw(c) }
            }
            view.changed = false
            Toast.makeText(this, "Disimpan sebagai salinan baharu", Toast.LENGTH_SHORT).show()
        }
        val sigFile = File(filesDir, "tandatangan.png")
        fun newSig() {
            val pad = DrawView(this).apply { size = 8f; color = Color.BLACK
                page = Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) } }
            val wrap = FrameLayout(this).apply { addView(pad, FrameLayout.LayoutParams(-1, dp(180))) }
            AlertDialog.Builder(this).setTitle("Lukis tandatangan").setView(wrap).setPositiveButton("Guna") { _, _ ->
                val b = Bitmap.createBitmap(800, 300, Bitmap.Config.ARGB_8888)
                val c = Canvas(b); pad.strokes.forEach { it.draw(c) }
                sigFile.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                view.stampW = 0f; view.stamp = b
                Toast.makeText(this, "Ketik tempat tandatangan", Toast.LENGTH_SHORT).show()
            }.show()
        }
        button("✒️ Sign") {
            if (!sigFile.exists()) newSig() else {
                view.stampW = 0f; view.stamp = BitmapFactory.decodeFile(sigFile.path)
                Toast.makeText(this, "Ketik tempat tandatangan (tekan lama untuk lukis baharu)", Toast.LENGTH_SHORT).show()
            }
        }
        bar.getChildAt(bar.childCount - 1).setOnLongClickListener { newSig(); true }
        label.setBackgroundColor(-1); label.setTextColor(Color.BLACK); label.setPadding(dp(12), dp(8), dp(12), dp(8))
        root.addView(label)
        root.addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(HorizontalScrollView(this).apply { addView(bar) })
        setContentView(root)
        show()
        if (intent.getBooleanExtra("taip", false)) typeText()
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
