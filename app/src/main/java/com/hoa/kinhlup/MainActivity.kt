package com.hoa.kinhlup

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.Preview
import androidx.camera.core.TorchState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var frozenView: ZoomImageView
    private lateinit var focusRing: View
    private lateinit var panel: View
    private lateinit var topBar: View
    private lateinit var tvZoom: TextView
    private lateinit var tvFilter: TextView
    private lateinit var tvFrozenTag: TextView
    private lateinit var zoomBar: SeekBar
    private lateinit var exposureBar: SeekBar
    private lateinit var btnTorch: Button
    private lateinit var btnFreeze: Button
    private lateinit var btnFilter: Button
    private lateinit var btnSave: Button
    private lateinit var btnSwitch: Button

    private var cameraProvider: ProcessCameraProvider? = null
    private var camera: Camera? = null
    private var lastCameraInfo: CameraInfo? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK

    private var torchOn = false
    private var frozen = false
    private var frozenBitmap: Bitmap? = null
    private var filterIndex = 0
    private var exposureMin = 0
    private var panelVisible = true
    private var pendingSave: Bitmap? = null

    private val prefs by lazy { getSharedPreferences("kinhlup", MODE_PRIVATE) }

    private val filterNames = arrayOf(
        "Bình thường",
        "Tương phản cao",
        "Đen trắng rõ nét",
        "Âm bản (chữ trắng nền đen)",
        "Chữ vàng nền đen",
        "Chữ xanh nền đen"
    )

    private val cameraPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startCamera()
            else toast("Cần quyền Camera để dùng kính lúp. Vào Cài đặt > Ứng dụng > Kính Lúp > Quyền.")
        }

    private val storagePermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val bmp = pendingSave
            pendingSave = null
            if (granted && bmp != null) writeToGallery(bmp)
            else if (!granted) toast("Cần quyền bộ nhớ để lưu ảnh")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        previewView = findViewById(R.id.previewView)
        frozenView = findViewById(R.id.frozenView)
        focusRing = findViewById(R.id.focusRing)
        panel = findViewById(R.id.panel)
        topBar = findViewById(R.id.topBar)
        tvZoom = findViewById(R.id.tvZoom)
        tvFilter = findViewById(R.id.tvFilter)
        tvFrozenTag = findViewById(R.id.tvFrozenTag)
        zoomBar = findViewById(R.id.zoomBar)
        exposureBar = findViewById(R.id.exposureBar)
        btnTorch = findViewById(R.id.btnTorch)
        btnFreeze = findViewById(R.id.btnFreeze)
        btnFilter = findViewById(R.id.btnFilter)
        btnSave = findViewById(R.id.btnSave)
        btnSwitch = findViewById(R.id.btnSwitch)

        // TextureView: can thiet de ap bo loc mau len hinh truc tiep va chup lai khung hinh
        previewView.implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        previewView.scaleType = PreviewView.ScaleType.FILL_CENTER

        filterIndex = prefs.getInt("filter", 0).coerceIn(0, filterNames.size - 1)

        setupControls()
        setupPreviewGestures()
        applyFilter()

        previewView.previewStreamState.observe(this) { state ->
            if (state == PreviewView.StreamState.STREAMING) applyFilter()
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) startCamera() else cameraPermission.launch(Manifest.permission.CAMERA)

        if (!prefs.getBoolean("hint_shown", false)) {
            Toast.makeText(
                this,
                "Mẹo: 2 ngón để zoom • Chạm để lấy nét • Chạm 2 lần ẩn/hiện bảng • Nút âm lượng để zoom",
                Toast.LENGTH_LONG
            ).show()
            prefs.edit().putBoolean("hint_shown", true).apply()
        }
    }

    // ---------------- CAMERA ----------------

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            cameraProvider = future.get()
            bindCamera()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindCamera() {
        val provider = cameraProvider ?: return
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        if (!safeHasCamera(provider, selector)) {
            toast("Không tìm thấy camera này")
            return
        }
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        provider.unbindAll()
        lastCameraInfo?.let {
            it.zoomState.removeObservers(this)
            it.torchState.removeObservers(this)
        }

        val cam = try {
            provider.bindToLifecycle(this, selector, preview)
        } catch (e: Exception) {
            toast("Không mở được camera: ${e.message}")
            return
        }
        camera = cam
        lastCameraInfo = cam.cameraInfo

        cam.cameraInfo.zoomState.observe(this) { z ->
            tvZoom.text = String.format(Locale.US, "x%.1f", z.zoomRatio)
            if (!zoomDragging) zoomBar.progress = (z.linearZoom * 100).toInt()
        }

        val hasFlash = cam.cameraInfo.hasFlashUnit()
        btnTorch.isEnabled = hasFlash
        btnTorch.alpha = if (hasFlash) 1f else 0.4f
        cam.cameraInfo.torchState.observe(this) { s ->
            torchOn = s == TorchState.ON
            btnTorch.isSelected = torchOn
        }

        val ex = cam.cameraInfo.exposureState
        if (ex.isExposureCompensationSupported) {
            val r = ex.exposureCompensationRange
            exposureMin = r.lower
            exposureBar.max = r.upper - r.lower
            exposureBar.progress = ex.exposureCompensationIndex - r.lower
            exposureBar.isEnabled = true
            exposureBar.alpha = 1f
        } else {
            exposureBar.isEnabled = false
            exposureBar.alpha = 0.4f
        }

        // Back camera: mo lai muc zoom lan truoc; Soi guong: zoom nho nhat
        val startZoom = if (lensFacing == CameraSelector.LENS_FACING_BACK)
            prefs.getFloat("linearZoom", 0.25f) else 0f
        cam.cameraControl.setLinearZoom(startZoom)

        btnSwitch.isSelected = lensFacing == CameraSelector.LENS_FACING_FRONT
        btnSwitch.text = if (lensFacing == CameraSelector.LENS_FACING_FRONT) "🔍\nKính lúp" else "🪞\nSoi gương"
        previewView.post { applyFilter() }
    }

    private fun safeHasCamera(p: ProcessCameraProvider, s: CameraSelector): Boolean =
        try { p.hasCamera(s) } catch (e: Exception) { false }

    // ---------------- DIEU KHIEN ----------------

    private var zoomDragging = false

    private fun setupControls() {
        zoomBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) camera?.cameraControl?.setLinearZoom(p / 100f)
            }
            override fun onStartTrackingTouch(sb: SeekBar) { zoomDragging = true }
            override fun onStopTrackingTouch(sb: SeekBar) { zoomDragging = false; saveZoom() }
        })

        exposureBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) camera?.cameraControl?.setExposureCompensationIndex(p + exposureMin)
            }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })

        btnTorch.setOnClickListener {
            val cam = camera ?: return@setOnClickListener
            if (!cam.cameraInfo.hasFlashUnit()) { toast("Camera này không có đèn"); return@setOnClickListener }
            cam.cameraControl.enableTorch(!torchOn)
        }
        btnFreeze.setOnClickListener { toggleFreeze() }
        btnFilter.setOnClickListener {
            filterIndex = (filterIndex + 1) % filterNames.size
            prefs.edit().putInt("filter", filterIndex).apply()
            applyFilter()
        }
        btnFilter.setOnLongClickListener {
            filterIndex = 0
            prefs.edit().putInt("filter", 0).apply()
            applyFilter()
            true
        }
        btnSave.setOnClickListener { savePhoto() }
        btnSwitch.setOnClickListener {
            if (frozen) toggleFreeze()
            saveZoom()
            lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
            bindCamera()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupPreviewGestures() {
        val scaleDetector = ScaleGestureDetector(this,
            object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(detector: ScaleGestureDetector): Boolean {
                    val cam = camera ?: return true
                    val z = cam.cameraInfo.zoomState.value ?: return true
                    val ratio = (z.zoomRatio * detector.scaleFactor)
                        .coerceIn(z.minZoomRatio, z.maxZoomRatio)
                    cam.cameraControl.setZoomRatio(ratio)
                    return true
                }
                override fun onScaleEnd(detector: ScaleGestureDetector) { saveZoom() }
            })

        val tapDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                focusAt(e.x, e.y); return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                togglePanel(); return true
            }
        })

        previewView.setOnTouchListener { _, ev ->
            scaleDetector.onTouchEvent(ev)
            if (!scaleDetector.isInProgress) tapDetector.onTouchEvent(ev)
            true
        }
    }

    private fun focusAt(x: Float, y: Float) {
        val cam = camera ?: return
        val point = previewView.meteringPointFactory.createPoint(x, y)
        val action = FocusMeteringAction.Builder(
            point, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE
        ).setAutoCancelDuration(5, TimeUnit.SECONDS).build()
        cam.cameraControl.startFocusAndMetering(action)

        focusRing.x = x - focusRing.width / 2f
        focusRing.y = y - focusRing.height / 2f
        focusRing.animate().cancel()
        focusRing.alpha = 1f
        focusRing.scaleX = 1.4f
        focusRing.scaleY = 1.4f
        focusRing.visibility = View.VISIBLE
        focusRing.animate().scaleX(1f).scaleY(1f).setDuration(200).withEndAction {
            focusRing.animate().alpha(0f).setStartDelay(700).setDuration(300).withEndAction {
                focusRing.visibility = View.INVISIBLE
            }.start()
        }.start()
    }

    private fun togglePanel() {
        panelVisible = !panelVisible
        val v = if (panelVisible) View.VISIBLE else View.GONE
        panel.visibility = v
        topBar.visibility = v
    }

    private fun stepZoom(delta: Float) {
        val cam = camera ?: return
        val z = cam.cameraInfo.zoomState.value ?: return
        cam.cameraControl.setLinearZoom((z.linearZoom + delta).coerceIn(0f, 1f))
    }

    private fun saveZoom() {
        if (lensFacing != CameraSelector.LENS_FACING_BACK) return
        val z = camera?.cameraInfo?.zoomState?.value ?: return
        prefs.edit().putFloat("linearZoom", z.linearZoom).apply()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> { stepZoom(0.05f); return true }
            KeyEvent.KEYCODE_VOLUME_DOWN -> { stepZoom(-0.05f); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            saveZoom(); return true
        }
        return super.onKeyUp(keyCode, event)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (frozen) { toggleFreeze(); return }
        @Suppress("DEPRECATION")
        super.onBackPressed()
    }

    override fun onStop() {
        super.onStop()
        saveZoom()
    }

    // ---------------- DUNG HINH ----------------

    private fun toggleFreeze() {
        if (!frozen) {
            val bmp = previewView.bitmap
            if (bmp == null) { toast("Chưa có hình để dừng"); return }
            frozenBitmap = bmp
            frozenView.setImageBitmap(bmp)
            frozenView.visibility = View.VISIBLE
            tvFrozenTag.visibility = View.VISIBLE
            frozen = true
            btnFreeze.text = "▶\nTiếp tục"
            btnFreeze.isSelected = true
            zoomBar.isEnabled = false
        } else {
            frozen = false
            frozenView.visibility = View.GONE
            tvFrozenTag.visibility = View.GONE
            frozenView.setImageDrawable(null)
            frozenBitmap = null
            btnFreeze.text = "⏸\nDừng hình"
            btnFreeze.isSelected = false
            zoomBar.isEnabled = true
        }
        applyFilter()
    }

    // ---------------- BO LOC MAU ----------------

    private fun contrast(c: Float): ColorMatrix {
        val t = (1f - c) * 128f
        return ColorMatrix(floatArrayOf(
            c, 0f, 0f, 0f, t,
            0f, c, 0f, 0f, t,
            0f, 0f, c, 0f, t,
            0f, 0f, 0f, 1f, 0f
        ))
    }

    private fun invert(): ColorMatrix = ColorMatrix(floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f
    ))

    /** Den trang + tang tuong phan + dao mau: chu toi tren nen sang -> chu sang tren nen den */
    private fun grayInverted(): ColorMatrix = ColorMatrix().apply {
        setSaturation(0f)
        postConcat(contrast(1.7f))
        postConcat(invert())
    }

    private fun filterMatrix(i: Int): ColorMatrix? = when (i) {
        1 -> ColorMatrix().apply { setSaturation(1.3f); postConcat(contrast(1.8f)) }
        2 -> ColorMatrix().apply { setSaturation(0f); postConcat(contrast(1.9f)) }
        3 -> grayInverted()
        4 -> grayInverted().apply { postConcat(ColorMatrix().apply { setScale(1f, 0.9f, 0f, 1f) }) }
        5 -> grayInverted().apply { postConcat(ColorMatrix().apply { setScale(0.3f, 1f, 1f, 1f) }) }
        else -> null
    }

    private fun applyFilter() {
        tvFilter.text = "🎨 " + filterNames[filterIndex]
        btnFilter.isSelected = filterIndex != 0
        val m = filterMatrix(filterIndex)
        val cf = m?.let { ColorMatrixColorFilter(it) }

        // Hinh truc tiep
        val tv = findTextureView(previewView)
        if (tv != null) {
            val paint = if (cf != null) Paint().apply { colorFilter = cf } else null
            tv.setLayerPaint(paint)
            previewView.setLayerType(View.LAYER_TYPE_NONE, null)
        } else {
            if (cf != null) previewView.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = cf })
            else previewView.setLayerType(View.LAYER_TYPE_NONE, null)
        }
        // Hinh dung
        frozenView.colorFilter = cf
    }

    private fun findTextureView(v: View): TextureView? {
        if (v is TextureView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findTextureView(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    // ---------------- LUU ANH ----------------

    private fun savePhoto() {
        val src = if (frozen) frozenBitmap else previewView.bitmap
        if (src == null) { toast("Chưa có hình để lưu"); return }

        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        filterMatrix(filterIndex)?.let { paint.colorFilter = ColorMatrixColorFilter(it) }
        Canvas(out).drawBitmap(src, 0f, 0f, paint)

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            pendingSave = out
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        writeToGallery(out)
    }

    private fun writeToGallery(bmp: Bitmap) {
        val name = "KinhLup_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/KinhLup")
            }
        }
        try {
            val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Không tạo được file")
            contentResolver.openOutputStream(uri)?.use { os ->
                bmp.compress(Bitmap.CompressFormat.JPEG, 95, os)
            }
            toast("Đã lưu vào Thư viện ảnh: Pictures/KinhLup")
        } catch (e: Exception) {
            toast("Lỗi lưu ảnh: ${e.message}")
        }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
