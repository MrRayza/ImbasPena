package my.imbaspena
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.pdf.PdfDocument
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.core.content.FileProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.*
import java.io.File

val GREEN = Color.parseColor("#00E676")
val CARD = Color.parseColor("#17201A")
fun Context.dp(n: Int) = (n * resources.displayMetrics.density).toInt()
fun Context.round(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(24).toFloat() }
fun Context.btn(t: String, f: () -> Unit) = Button(this).apply {
    text = t; isAllCaps = false; setTextColor(Color.BLACK); typeface = Typeface.DEFAULT_BOLD; background = round(GREEN); setOnClickListener { f() }
}

fun Context.ask(title: String, secret: Boolean = false, f: (String) -> Unit) {
    val e = EditText(this)
    if (secret) e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
    AlertDialog.Builder(this).setTitle(title).setView(e)
        .setPositiveButton("OK") { _, _ -> if (e.text.isNotBlank()) f(e.text.toString()) }
        .setNegativeButton("Batal", null).show()
}

fun Context.share(f: File) {
    val u = FileProvider.getUriForFile(this, "my.imbaspena.files", f)
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
        .putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Kongsi"))
}

fun Context.shareLocked(f: File) = ask("Kata laluan", true) { pw ->
    PDFBoxResourceLoader.init(applicationContext)
    val out = File(cacheDir, f.name)
    PDDocument.load(f).use { d ->
        d.protect(StandardProtectionPolicy(pw, pw, AccessPermission()).apply { encryptionKeyLength = 128 })
        d.save(out)
    }
    share(out)
}

fun watermark(src: File, out: File, text: String) = export(listOf(src), out) { _, c ->
    val w = c.clipBounds.width().toFloat(); val h = c.clipBounds.height().toFloat()
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55888888; textSize = 100f; textAlign = Paint.Align.CENTER }
    p.textSize = minOf(100f, 100f * w * .9f / p.measureText(text))
    c.rotate(-45f, w / 2, h / 2)
    c.drawText(text, w / 2, h / 2, p)
}

/** Susun, putar atau buang halaman, kemudian simpan sebagai salinan. */
fun Context.pages(src: File, out: File, done: () -> Unit) {
    val list = open(src).use { r -> MutableList(r.pageCount) { r.bitmap(it).let { b ->
        Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true) to intArrayOf(it, 0) } } }
    val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun draw() {
        box.removeAllViews()
        list.forEachIndexed { i, p ->
            val row = LinearLayout(this)
            row.addView(ImageView(this).apply { setImageBitmap(p.first); rotation = p.second[1].toFloat() }, dp(90), dp(110))
            fun b(t: String, f: () -> Unit) = row.addView(Button(this).apply { text = t; setOnClickListener { f(); draw() } }, dp(52), dp(52))
            b("↑") { if (i > 0) list.add(i - 1, list.removeAt(i)) }
            b("↓") { if (i < list.lastIndex) list.add(i + 1, list.removeAt(i)) }
            b("⟳") { p.second[1] = (p.second[1] + 90) % 360 }
            b("✕") { if (list.size > 1) list.removeAt(i) }
            box.addView(row)
        }
    }
    draw()
    AlertDialog.Builder(this).setTitle("Susun halaman").setView(ScrollView(this).apply { addView(box) })
        .setPositiveButton("Simpan salinan") { _, _ ->
            val doc = PdfDocument()
            open(src).use { r -> list.forEachIndexed { n, p ->
                val (i, deg) = p.second
                var b = r.bitmap(i)
                b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg.toFloat()) }, true)
                val page = doc.startPage(PdfDocument.PageInfo.Builder(b.width / 2, b.height / 2, n + 1).create())
                page.canvas.drawBitmap(b, null, Rect(0, 0, b.width / 2, b.height / 2), Paint(Paint.FILTER_BITMAP_FLAG))
                doc.finishPage(page)
            } }
            out.outputStream().use { doc.writeTo(it) }
            doc.close(); done()
        }.setNegativeButton("Batal", null).show()
}
