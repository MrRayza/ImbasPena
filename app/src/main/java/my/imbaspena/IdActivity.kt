package my.imbaspena
import android.Manifest
import android.animation.ValueAnimator
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Bundle
import android.view.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.camera.core.*
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.io.File

/** Bingkai kad berbucu bulat dengan garisan imbas yang bergerak. */
class CardOverlay(c: Context) : View(c) {
    val card = RectF()
    private var t = 0f
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1600; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val cw = w * .9f; val ch = cw * 54f / 85.6f
        card.set((w - cw) / 2, (h - ch) / 2, (w + cw) / 2, (h + ch) / 2)
    }
    override fun onDraw(c: Canvas) {
        val r = card.width() * 3.18f / 85.6f
        val hole = Path().apply { addRoundRect(card, r, r, Path.Direction.CW) }
        val dim = Path(hole).apply { addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW); fillType = Path.FillType.EVEN_ODD }
        c.drawPath(dim, Paint().apply { color = 0xB0000000.toInt() })
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN; style = Paint.Style.STROKE; strokeWidth = context.dp(3).toFloat() }
        c.drawPath(hole, p)
        val y = card.top + card.height() * t
        c.save(); c.clipPath(hole)
        p.shader = LinearGradient(0f, y - context.dp(24), 0f, y, 0x0000E676, 0x6600E676, Shader.TileMode.CLAMP)
        p.style = Paint.Style.FILL
        c.drawRect(card.left, y - context.dp(24), card.right, y, p)
        p.shader = null; c.drawRect(card.left, y, card.right, y + context.dp(2), p)
        c.restore()
    }
}

class IdActivity : ComponentActivity() {
    private var front: Bitmap? = null
    private lateinit var controller: LifecycleCameraController
    private val permission = registerForActivityResult(RequestPermission()) { ok -> if (ok) start() else finish() }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start()
        else permission.launch(Manifest.permission.CAMERA)
    }

    private fun start() {
        controller = LifecycleCameraController(this)
        controller.bindToLifecycle(this)
        val preview = PreviewView(this).apply { controller = this@IdActivity.controller }
        val overlay = CardOverlay(this)
        val title = TextView(this).apply { textSize = 18f; setTextColor(-1); gravity = Gravity.CENTER; setPadding(dp(16), dp(48), dp(16), 0) }
        fun label() { title.text = if (front == null) "Bahagian DEPAN\nLetakkan kad penuh dalam bingkai" else "Bahagian BELAKANG\nTerbalikkan kad" }
        label()
        val shoot = btn("📷 Tangkap") {}
        shoot.setOnClickListener {
            shoot.isEnabled = false
            controller.takePicture(ContextCompat.getMainExecutor(this), object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    val crop = image.cropRect
                    val turn = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
                    val seen = Bitmap.createBitmap(image.toBitmap(), crop.left, crop.top, crop.width(), crop.height(), turn, true)
                    image.close()
                    // potong tepat pada kawasan bingkai
                    val k = seen.width.toFloat() / preview.width
                    val x = (overlay.card.left * k).toInt().coerceAtLeast(0)
                    val y = (overlay.card.top * k).toInt().coerceAtLeast(0)
                    val card = Bitmap.createBitmap(seen, x, y, minOf((overlay.card.width() * k).toInt(), seen.width - x),
                        minOf((overlay.card.height() * k).toInt(), seen.height - y))
                    confirm(card) { ok ->
                        shoot.isEnabled = true
                        val first = front
                        if (ok && first == null) { front = card; label() }
                        else if (ok && first != null) {
                            idPage(first, card, File(filesDir, "KadID_${System.currentTimeMillis()}.pdf"))
                            Toast.makeText(this@IdActivity, "Kad ID disimpan dalam Fail", Toast.LENGTH_LONG).show()
                            finish()
                        }
                    }
                }
                override fun onError(e: ImageCaptureException) {
                    shoot.isEnabled = true
                    Toast.makeText(this@IdActivity, "Gagal: ${e.message}", Toast.LENGTH_LONG).show()
                }
            })
        }
        setContentView(FrameLayout(this).apply {
            addView(preview); addView(overlay); addView(title, FrameLayout.LayoutParams(-1, -2))
            addView(shoot, FrameLayout.LayoutParams(dp(200), dp(60), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(48) })
        })
    }

    private fun confirm(card: Bitmap, done: (Boolean) -> Unit) {
        val round = Bitmap.createBitmap(card.width, card.height, Bitmap.Config.ARGB_8888)
        val r = card.width * 3.18f / 85.6f
        Canvas(round).drawRoundRect(RectF(0f, 0f, card.width.toFloat(), card.height.toFloat()), r, r,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(card, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) })
        val image = ImageView(this).apply { setImageBitmap(round); adjustViewBounds = true; setPadding(dp(16), dp(16), dp(16), dp(16)) }
        android.app.AlertDialog.Builder(this).setView(image).setCancelable(false)
            .setPositiveButton("Guna") { _, _ -> done(true) }
            .setNegativeButton("Ambil semula") { _, _ -> done(false) }.show()
    }
}
