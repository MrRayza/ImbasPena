package my.imbaspena
import android.app.AlertDialog
import android.content.*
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
        val bar = LinearLayout(this).apply { setPadding(dp(4), dp(4), dp(4), dp(4)) }
        fun button(t: String, f: () -> Unit) = bar.addView(btn(t, f), LinearLayout.LayoutParams(0, dp(64), 1f).apply { setMargins(dp(4), 0, dp(4), 0) })
        button("📷 Imbas") { startScan() }
        button("📄 Import") { pick.launch(arrayOf("application/pdf")) }
        button("➕ Gabung") { merge() }
        root.addView(bar)
        list.setOnItemClickListener { _, _, i, _ -> menu(files[i]) }
        setContentView(root)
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
                row.addView(ImageView(c).apply { setImageBitmap(thumb) }, dp(56), dp(72))
                row.addView(TextView(c).apply {
                    text = files[i].nameWithoutExtension + "\n" + android.text.format.DateFormat.format("dd/MM/yyyy HH:mm", files[i].lastModified())
                    textSize = 16f; setTextColor(-1); setPadding(dp(12), dp(8), 0, 0)
                })
                return row
            }
        }
    }

    private fun startScan() {
        val o = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(true).setPageLimit(50)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_PDF)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL).build()
        GmsDocumentScanning.getClient(o).getStartScanIntent(this)
            .addOnSuccessListener { scan.launch(IntentSenderRequest.Builder(it).build()) }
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
