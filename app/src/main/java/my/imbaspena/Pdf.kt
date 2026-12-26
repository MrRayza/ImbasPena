package my.imbaspena
import android.graphics.*
import android.graphics.pdf.*
import android.os.ParcelFileDescriptor
import java.io.File

fun open(f: File) = PdfRenderer(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY))

fun PdfRenderer.bitmap(i: Int): Bitmap = openPage(i).use { p ->
    val b = Bitmap.createBitmap(p.width * 2, p.height * 2, Bitmap.Config.ARGB_8888)
    b.eraseColor(Color.WHITE)
    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
    b
}

/** Salin semua halaman ke PDF baharu, dengan lukisan tambahan jika ada. */
fun export(src: List<File>, out: File, draw: (Int, Canvas) -> Unit = { _, _ -> }) {
    val doc = PdfDocument()
    var n = 0
    src.forEach { f -> open(f).use { r ->
        for (i in 0 until r.pageCount) {
            val b = r.bitmap(i)
            val page = doc.startPage(PdfDocument.PageInfo.Builder(b.width / 2, b.height / 2, ++n).create())
            page.canvas.scale(.5f, .5f)
            page.canvas.drawBitmap(b, 0f, 0f, null)
            draw(i, page.canvas)
            doc.finishPage(page)
        }
    } }
    val tmp = File(out.path + ".tmp")
    tmp.outputStream().use { doc.writeTo(it) }
    doc.close()
    tmp.renameTo(out)
}
