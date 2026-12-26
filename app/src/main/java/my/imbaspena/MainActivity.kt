package my.imbaspena
import android.app.AlertDialog
import android.content.*
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.core.content.FileProvider
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.documentscanner.*
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private lateinit var list: ListView
    private var files = listOf<File>()
    private var saving: File? = null

    private fun newFile(p: String) = File(filesDir, "${p}_${System.currentTimeMillis()}.pdf")
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun copyIn(uri: android.net.Uri, p: String) {
        val f = newFile(p)
        contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } }
        refresh()
    }

    private val scan = registerForActivityResult(StartIntentSenderForResult()) { r ->
        GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pdf?.let { copyIn(it.uri, "Imbasan") }
    }
    private val pick = registerForActivityResult(OpenDocument()) { it?.let { u -> copyIn(u, "Borang") } }
    private val save = registerForActivityResult(CreateDocument("application/pdf")) { u ->
        val f = saving
        if (u != null && f != null) contentResolver.openOutputStream(u)?.use { o -> f.inputStream().use { it.copyTo(o) } }
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        saving = s?.getString("s")?.let { File(it) }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(0xFF0B0F0C.toInt()) }
        root.addView(TextView(this).apply { text = "ImbasPena"; textSize = 28f; setTextColor(GREEN); typeface = android.graphics.Typeface.DEFAULT_BOLD; setPadding(dp(16), dp(20), dp(16), 0) })
        root.addView(TextView(this).apply { text = "Imbas • Tulis • Kongsi"; setTextColor(0xFF8FA396.toInt()); setPadding(dp(16), 0, dp(16), dp(12)) })
        root.addView(EditText(this).apply {
            hint = "🔍 Cari dokumen"; setSingleLine(); setTextColor(-1); setHintTextColor(0xFF8FA396.toInt()); background = round(CARD); setPadding(dp(16), dp(12), dp(16), dp(12))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { query = s.toString(); refresh() }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), 0, dp(12), dp(12)) })
        list = ListView(this).apply { divider = android.graphics.drawable.ColorDrawable(0); dividerHeight = dp(8); setPadding(dp(8), 0, dp(8), 0) }
        root.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        val empty = TextView(this).apply { text = "📄\n\nTiada dokumen\nTekan Imbas untuk bermula"; gravity = android.view.Gravity.CENTER; textSize = 18f; setTextColor(0xFF8FA396.toInt()) }
        root.addView(empty, LinearLayout.LayoutParams(-1, 0, 1f)); list.emptyView = empty
        list.setOnItemClickListener { _, _, i, _ -> menu(files[i]) }
        val screen = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setBackgroundColor(0xFF0B0F0C.toInt()) }
        root.fitsSystemWindows = false
        val tools = tools()
        val body = FrameLayout(this).apply { addView(root); addView(tools) }
        screen.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        val nav = LinearLayout(this).apply { setBackgroundColor(CARD) }
        fun tab(t: String, f: () -> Unit) = nav.addView(TextView(this).apply { text = t; gravity = android.view.Gravity.CENTER; setTextColor(-1); setPadding(0, dp(10), 0, dp(10)); setOnClickListener { f() } }, LinearLayout.LayoutParams(0, -2, 1f))
        fun showTools(on: Boolean) {
            tools.visibility = if (on) 0 else 8; root.visibility = if (on) 8 else 0
            for (n in listOf(0, 2)) (nav.getChildAt(n) as TextView).setTextColor(if ((n == 2) == on) GREEN else -1)
        }
        tab("📁\nFail") { showTools(false) }
        tab("📷\nImbas") { startScan() }
        tab("🧰\nAlat") { showTools(true) }
        nav.background = round(CARD)
        screen.addView(nav, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(4), dp(12), dp(8)) })
        showTools(false)
        setContentView(screen)
    }
    override fun onSaveInstanceState(o: Bundle) { super.onSaveInstanceState(o); o.putString("s", saving?.path) }
    override fun onResume() { super.onResume(); refresh() }

    private var query = ""
    private fun refresh() {
        files = filesDir.listFiles { f -> f.extension == "pdf" && f.name.contains(query, true) }!!.sortedByDescending { it.lastModified() }
        list.adapter = object : BaseAdapter() {
            override fun getCount() = files.size
            override fun getItem(i: Int) = files[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, v: android.view.View?, p: android.view.ViewGroup): android.view.View {
                val c = this@MainActivity
                val row = LinearLayout(c).apply { background = c.round(CARD); setPadding(dp(10), dp(10), dp(10), dp(10)) }
                val thumb = runCatching { open(files[i]).use { it.bitmap(0) } }.getOrNull()
                row.addView(ImageView(c).apply { setImageBitmap(thumb); scaleType = ImageView.ScaleType.CENTER_CROP; background = c.round(-1); clipToOutline = true }, dp(56), dp(72))
                row.addView(TextView(c).apply {
                    text = files[i].nameWithoutExtension + "\n" + android.text.format.DateFormat.format("dd/MM/yyyy HH:mm", files[i].lastModified())
                    textSize = 16f; setTextColor(-1); setPadding(dp(12), dp(8), 0, 0)
                })
                return row
            }
        }
    }

    private fun choose(f: (File) -> Unit) {
        val all = filesDir.listFiles { x -> x.extension == "pdf" }!!.sortedByDescending { it.lastModified() }
        if (all.isEmpty()) toast("Imbas atau import dokumen dahulu")
        else AlertDialog.Builder(this).setTitle("Pilih dokumen")
            .setItems(all.map { it.nameWithoutExtension }.toTypedArray()) { _, i -> f(all[i]) }.show()
    }
    private fun fill(f: File, type: Boolean = false) =
        startActivity(Intent(this, FillActivity::class.java).putExtra("f", f.path).putExtra("taip", type))

    private val images = registerForActivityResult(OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) thread {
            runCatching { imagesToPdf(uris, newFile("Imej")) }
            runOnUiThread { refresh(); toast("Disimpan dalam Fail") }
        }
    }

    private fun tools(): android.view.View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(8), dp(8), dp(24)) }
        fun section(title: String, vararg items: Triple<String, String, () -> Unit>) {
            box.addView(TextView(this).apply { text = title; textSize = 22f; setTextColor(-1); typeface = android.graphics.Typeface.DEFAULT_BOLD; setPadding(dp(8), dp(16), 0, dp(8)) })
            items.toList().chunked(4).forEach { four ->
                val row = LinearLayout(this)
                four.forEach { (icon, name, act) ->
                    val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER_HORIZONTAL; setOnClickListener { act() } }
                    cell.addView(TextView(this).apply { text = icon; textSize = 24f; gravity = android.view.Gravity.CENTER
                        background = android.graphics.drawable.GradientDrawable().apply { shape = 1; setColor(0xFF163325.toInt()) } }, dp(60), dp(60))
                    cell.addView(TextView(this).apply { text = name; textSize = 13f; setTextColor(-1); gravity = android.view.Gravity.CENTER; setPadding(0, dp(6), 0, dp(10)) })
                    row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
                }
                repeat(4 - four.size) { row.addView(android.view.View(this), LinearLayout.LayoutParams(0, 1, 1f)) }
                box.addView(row)
            }
        }
        section("Imbas",
            Triple("📷", "Dokumen", { startScan() }),
            Triple("🪪", "Kad ID", { scanIdFront() }),
            Triple("🔤", "Ekstrak Teks", { choose { ocr(it) } }))
        section("Import",
            Triple("🖼️", "Import Imej", { images.launch(arrayOf("image/*")) }),
            Triple("📥", "Import PDF", { pick.launch(arrayOf("application/pdf")) }))
        section("Tukar",
            Triple("📝", "Ke Word (teks)", { choose { toWord(it) } }),
            Triple("🏞️", "PDF ke Imej", { choose { toImages(it, false) } }),
            Triple("📜", "Imej Panjang", { choose { toImages(it, true) } }))
        section("Sunting",
            Triple("⌨️", "Isi (Taip)", { choose { fill(it, true) } }),
            Triple("✍️", "Isi (Tulis)", { choose { fill(it) } }),
            Triple("✒️", "Tandatangan", { choose { fill(it) } }),
            Triple("💧", "Tera Air", { choose { f -> ask("Teks tera air") { watermark(f, newFile("TeraAir"), it); refresh(); toast("Disimpan dalam Fail") } } }),
            Triple("🗂️", "Susun Halaman", { choose { pages(it, newFile("Susun")) { refresh() } } }),
            Triple("➕", "Gabung", { merge() }),
            Triple("🔒", "Kata Laluan", { choose { shareLocked(it) } }))
        return ScrollView(this).apply { addView(box) }
    }

    private fun toImages(f: File, long: Boolean) {
        runCatching {
            val pics = open(f).use { r -> (0 until r.pageCount).map { r.bitmap(it) } }
            val out = if (!long) pics else listOf(Bitmap.createBitmap(pics.maxOf { it.width }, pics.sumOf { it.height }, Bitmap.Config.RGB_565).also { b ->
                val c = Canvas(b); c.drawColor(-1); var y = 0f
                pics.forEach { c.drawBitmap(it, 0f, y, null); y += it.height }
            })
            shareFiles(out.mapIndexed { i, b -> File(cacheDir, "${f.nameWithoutExtension}_${i + 1}.jpg").also { j ->
                j.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } } }, "image/jpeg")
        }.onFailure { toast("Gagal: dokumen mungkin terlalu panjang") }
    }

    private fun toWord(f: File) {
        toast("Menukar…")
        thread {
            runCatching {
                val out = File(cacheDir, f.nameWithoutExtension + ".docx")
                docx(readText(f), out)
                runOnUiThread { shareFiles(listOf(out), "application/vnd.openxmlformats-officedocument.wordprocessingml.document") }
            }.onFailure { runOnUiThread { toast("Gagal menukar") } }
        }
    }

    private fun readText(f: File): String {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return open(f).use { r -> (0 until r.pageCount).joinToString("\n\n") {
            Tasks.await(client.process(InputImage.fromBitmap(r.bitmap(it), 0))).text
        } }
    }

    private val idFront get() = File(cacheDir, "id_depan.pdf")

    private val frontScan = registerForActivityResult(StartIntentSenderForResult()) { r ->
        GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pdf?.let { pdf ->
            contentResolver.openInputStream(pdf.uri)?.use { i -> idFront.outputStream().use { i.copyTo(it) } }
            askBack()
        }
    }
    private val backScan = registerForActivityResult(StartIntentSenderForResult()) { r ->
        val pdf = GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pdf
        if (pdf == null) askBack() else runCatching {
            val back = File(cacheDir, "id_belakang.pdf")
            contentResolver.openInputStream(pdf.uri)!!.use { i -> back.outputStream().use { i.copyTo(it) } }
            idPage(idFront, back, newFile("KadID"))
            idFront.delete(); back.delete()
            refresh(); toast("Kad ID depan dan belakang disimpan dalam Fail")
        }.onFailure { toast("Gagal: ${it.message}") }
    }

    private fun scanIdFront() {
        toast("Imbas bahagian DEPAN kad")
        startScan(1, frontScan)
    }

    private fun askBack() {
        AlertDialog.Builder(this).setTitle("Bahagian belakang")
            .setMessage("Bahagian depan sudah diimbas. Terbalikkan kad, kemudian imbas bahagian belakang.")
            .setCancelable(false)
            .setPositiveButton("Imbas belakang") { _, _ -> startScan(1, backScan) }
            .setNegativeButton("Batal") { _, _ -> idFront.delete() }.show()
    }

    private fun startScan(limit: Int = 50, target: androidx.activity.result.ActivityResultLauncher<IntentSenderRequest> = scan) {
        val o = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(limit)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        GmsDocumentScanning.getClient(o).getStartScanIntent(this)
            .addOnSuccessListener { target.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener { toast("Pengimbas gagal: ${it.message}") }
    }

    private fun menu(f: File) {
        val items = arrayOf("✍️ Buka / tulis", "OCR (salin teks)", "Kongsi", "Simpan ke telefon", "Tukar nama", "Padam", "Susun / putar / pisah halaman", "Tera air", "Kongsi dengan kata laluan")
        AlertDialog.Builder(this).setTitle(f.name).setItems(items) { _, i ->
            when (i) {
                0 -> startActivity(Intent(this, FillActivity::class.java).putExtra("f", f.path))
                1 -> ocr(f)
                2 -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("application/pdf")
                    .putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(this, "my.imbaspena.files", f))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Kongsi"))
                3 -> { saving = f; save.launch(f.name) }
                4 -> rename(f)
                6 -> pages(f, newFile("Susun")) { refresh() }
                7 -> ask("Teks tera air") { watermark(f, newFile("TeraAir"), it); refresh() }
                8 -> shareLocked(f)
                5 -> AlertDialog.Builder(this).setMessage("Padam ${f.name}?")
                    .setPositiveButton("Padam") { _, _ -> f.delete(); refresh() }
                    .setNegativeButton("Batal", null).show()
            }
        }.show()
    }

    private fun rename(f: File) {
        val e = EditText(this).apply { setText(f.nameWithoutExtension) }
        AlertDialog.Builder(this).setView(e).setPositiveButton("OK") { _, _ ->
            val t = File(filesDir, e.text.toString().replace("/", "-") + ".pdf")
            if (t.exists()) toast("Nama sudah wujud") else f.renameTo(t)
            refresh()
        }.show()
    }

    private fun merge() {
        val src = files
        val on = BooleanArray(src.size)
        AlertDialog.Builder(this).setMultiChoiceItems(src.map { it.name }.toTypedArray(), on) { _, i, c -> on[i] = c }
            .setPositiveButton("Gabung") { _, _ ->
                val chosen = src.filterIndexed { i, _ -> on[i] }
                if (chosen.size > 1) thread {
                    runCatching { export(chosen, newFile("Gabung")) }
                    runOnUiThread { refresh() }
                }
            }.show()
    }

    private fun ocr(f: File) {
        toast("Membaca teks…")
        thread {
            val text = runCatching {
                val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                open(f).use { r -> (0 until r.pageCount).joinToString("\n\n") {
                    Tasks.await(client.process(InputImage.fromBitmap(r.bitmap(it), 0))).text
                } }
            }.getOrElse { "Ralat: ${it.message}" }
            runOnUiThread {
                AlertDialog.Builder(this).setMessage(text).setPositiveButton("Salin") { _, _ ->
                    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("OCR", text))
                }.show()
            }
        }
    }
}
