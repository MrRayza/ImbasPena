package my.imbaspena
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.util.zip.*

fun Context.shareFiles(files: List<File>, mime: String) {
    val uris = ArrayList(files.map { FileProvider.getUriForFile(this, "my.imbaspena.files", it) })
    val i = Intent(Intent.ACTION_SEND_MULTIPLE).setType(mime).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    startActivity(Intent.createChooser(i, "Kongsi / simpan"))
}

fun Context.imagesToPdf(uris: List<Uri>, out: File) {
    val doc = PdfDocument()
    uris.forEachIndexed { n, u ->
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }
        val opt = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 1600) }
        var b = contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, opt) }!!
        val deg = when (contentResolver.openInputStream(u)!!.use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1) }) {
            3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f }
        if (deg != 0f) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(deg) }, true)
        val h = 595 * b.height / b.width
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, h, n + 1).create())
        page.canvas.drawBitmap(b, null, Rect(0, 0, 595, h), Paint(Paint.FILTER_BITMAP_FLAG))
        doc.finishPage(page)
    }
    out.outputStream().use { doc.writeTo(it) }
    doc.close()
}

fun docx(text: String, out: File) = ZipOutputStream(out.outputStream()).use { z ->
    fun add(name: String, body: String) { z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray()); z.closeEntry() }
    add("[Content_Types].xml", """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>""")
    add("_rels/.rels", """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="r1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
    val body = text.lines().joinToString("") { "<w:p><w:r><w:t xml:space=\"preserve\">" + android.text.TextUtils.htmlEncode(it) + "</w:t></w:r></w:p>" }
    add("word/document.xml", """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>""" + body + "</w:body></w:document>")
}

/** Depan dan belakang pada satu halaman A4, mengikut saiz sebenar kad (85.6 x 54 mm). */
fun idPage(front: File, back: File, out: File) {
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
    listOf(front, back).forEachIndexed { n, f ->
        var b = open(f).use { it.bitmap(0) }
        if (b.height > b.width) b = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true)
        // saiz tepat kad ID-1 dengan bucu bulat 3.18 mm
        val dst = RectF(176f, 180f + n * 200, 419f, 333f + n * 200)
        val ratio = dst.width() / dst.height()
        val cw = minOf(b.width, (b.height * ratio).toInt())
        val ch = minOf(b.height, (b.width / ratio).toInt())
        val src = Rect((b.width - cw) / 2, (b.height - ch) / 2, (b.width + cw) / 2, (b.height + ch) / 2)
        val clip = Path().apply { addRoundRect(dst, 9f, 9f, Path.Direction.CW) }
        page.canvas.save()
        page.canvas.clipPath(clip)
        page.canvas.drawBitmap(b, src, dst, Paint(Paint.FILTER_BITMAP_FLAG))
        page.canvas.restore()
        page.canvas.drawPath(clip, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = .5f; color = Color.GRAY })
    }
    doc.finishPage(page)
    out.outputStream().use { doc.writeTo(it) }
    doc.close()
}
