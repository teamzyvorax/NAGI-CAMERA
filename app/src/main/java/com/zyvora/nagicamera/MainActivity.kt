package com.zyvora.nagicamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.media.MediaScannerConnection
import android.os.Environment
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.app.AlertDialog
import android.graphics.drawable.GradientDrawable
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.core.Camera
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraEffect
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.camera.media3.effect.Media3Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.SingleColorLut
import androidx.media3.common.Effect
import android.graphics.Color
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var recordButton: Button
    private lateinit var photoButton: Button
    private lateinit var statusText: TextView
    private lateinit var capabilityText: TextView
    private lateinit var lensButton: Button
    private lateinit var frontLensButton: Button
    private lateinit var zoomBar: SeekBar
    private lateinit var zoomText: TextView
    private lateinit var exposureButton: Button
    private lateinit var isoBar: SeekBar
    private lateinit var isoText: TextView
    private lateinit var shutterBar: SeekBar
    private lateinit var shutterText: TextView
    private lateinit var focusBar: SeekBar
    private lateinit var focusText: TextView
    private lateinit var lutText: TextView
    private var lastCubeData: List<FloatArray>? = null
    private var lastCubeSize: Int = 0

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var videoCapture: VideoCapture<Recorder>? = null
    private var imageCapture: ImageCapture? = null
    private var media3Effect: Media3Effect? = null
    private var activeLut: SingleColorLut? = null
    private val retiredLuts = mutableListOf<SingleColorLut>()
    private var activeRecording: Recording? = null
    private var isBinding = false
    private var manualExposureSupported = false
    private var focusSupported = false
    private var sensitivityRange: android.util.Range<Int>? = null
    private var exposureTimeRange: android.util.Range<Long>? = null
    private var minFocusDistance = 0f
    private var manualExposureEnabled = false
    private var selectedIso = 400
    private var selectedExposureNs = 10_000_000L
    private var selectedFocusDiopters = 0f

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) previewView.post { startCamera() }
            else {
                statusText.text = "CAMERA PERMISSION DENIED"
                toast("Camera permission is required to use NAGI CAMERA.")
            }
        }
    private val audioPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            startRecordingInternal(withAudio = granted)
        }
    private val lutPicker =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importCubeLut(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildCameraUi()
        if (hasPermission(Manifest.permission.CAMERA)) previewView.post { startCamera() }
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun buildCameraUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF080B12.toInt())
            setPadding(dp(14), dp(10), dp(14), dp(18))
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(0xFF080B12.toInt())
            addView(page)
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(12))
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(makeText("NAGI CAMERA", 20f, 0xFFF4F6FC.toInt()).apply {
            gravity = Gravity.START
            setPadding(0, 0, 0, 0)
            typeface = android.graphics.Typeface.create("sans-serif-black", android.graphics.Typeface.BOLD)
        })
        brand.addView(makeText("CINEMATIC MOBILE CAMERA", 9f, 0xFF7F8DA8.toInt()).apply {
            gravity = Gravity.START
            setPadding(0, dp(2), 0, 0)
            letterSpacing = 0.14f
        })
        header.addView(brand, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(makeText("●  LIVE", 10f, 0xFF65E6B2.toInt()).apply {
            background = roundedPanel(0xFF102B27.toInt(), 0xFF246B58.toInt(), 18f)
            setPadding(dp(12), dp(7), dp(12), dp(7))
        })
        page.addView(header)

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            keepScreenOn = true
            background = roundedPanel(0xFF151B28.toInt(), 0xFF35435D.toInt(), 22f)
            clipToOutline = true
        }
        page.addView(previewView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(290)
        ).apply { bottomMargin = dp(10) })

        statusText = makeText("CAMERA WAITING", 11f, 0xFFB9C5D9.toInt()).apply {
            gravity = Gravity.START
            background = roundedPanel(0xFF121927.toInt(), 0xFF27354B.toInt(), 12f)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        page.addView(statusText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })

        page.addView(sectionTitle("📷  CAMERA"))
        val cameraSwitchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = roundedPanel(0xFF111827.toInt(), 0xFF27354B.toInt(), 16f)
        }
        lensButton = Button(this).apply {
            text = "📷  REAR"
            isAllCaps = false
            setOnClickListener { selectLens(CameraSelector.LENS_FACING_BACK) }
        }
        frontLensButton = Button(this).apply {
            text = "🤳  FRONT"
            isAllCaps = false
            setOnClickListener { selectLens(CameraSelector.LENS_FACING_FRONT) }
        }
        style3DButton(lensButton)
        style3DButton(frontLensButton)
        cameraSwitchBar.addView(lensButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            setMargins(dp(3), dp(2), dp(3), dp(2))
        })
        cameraSwitchBar.addView(frontLensButton, LinearLayout.LayoutParams(0, dp(46), 1f).apply {
            setMargins(dp(3), dp(2), dp(3), dp(2))
        })
        page.addView(cameraSwitchBar, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(8) })

        photoButton = Button(this).apply {
            text = "📸  TAKE PHOTO • JPEG"
            isAllCaps = false
            style3DButton(this)
            setOnClickListener { takePhoto() }
        }
        page.addView(photoButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { setMargins(dp(4), dp(2), dp(4), dp(12)) })

        page.addView(sectionTitle("🔍  LENS CONTROL"))
        zoomText = makeText("ZOOM  •  1.0x", 11f, 0xFFE3EAF7.toInt()).apply { gravity = Gravity.START }
        page.addView(zoomText)
        zoomBar = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(listener { p ->
                val z = activeCamera?.cameraInfo?.zoomState?.value ?: return@listener
                val ratio = z.minZoomRatio + (z.maxZoomRatio - z.minZoomRatio) * p / 100f
                activeCamera?.cameraControl?.setZoomRatio(ratio)
                zoomText.text = "ZOOM  •  %.1fx".format(ratio)
            })
        }
        page.addView(zoomBar)

        page.addView(sectionTitle("☀️  MANUAL EXPOSURE"))
        exposureButton = Button(this).apply {
            text = "EXPOSURE: AUTO"
            isAllCaps = false
            setOnClickListener {
                if (!manualExposureSupported) toast("Manual ISO/shutter not supported by this camera.")
                else {
                    manualExposureEnabled = !manualExposureEnabled
                    text = if (manualExposureEnabled) "EXPOSURE: MANUAL" else "EXPOSURE: AUTO"
                    applyManualSettings()
                }
            }
        }
        style3DButton(exposureButton)
        page.addView(exposureButton, buttonParams())
        isoText = makeText("ISO: AUTO", 11f, 0xFFE3EAF7.toInt()).apply { gravity = Gravity.START }
        page.addView(isoText)
        isoBar = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(listener { p ->
                val r = sensitivityRange ?: return@listener
                selectedIso = r.lower + ((r.upper - r.lower) * p / 100f).roundToInt()
                isoText.text = "ISO: $selectedIso"
                applyManualSettings()
            })
        }
        page.addView(isoBar)
        shutterText = makeText("SHUTTER: AUTO", 11f, 0xFFE3EAF7.toInt()).apply { gravity = Gravity.START }
        page.addView(shutterText)
        shutterBar = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(listener { p ->
                val r = exposureTimeRange ?: return@listener
                val low = r.lower.coerceAtLeast(1L).toDouble()
                val high = r.upper.toDouble().coerceAtLeast(low)
                selectedExposureNs = exp(ln(low) + (ln(high) - ln(low)) * p / 100.0).toLong()
                shutterText.text = "SHUTTER: 1/${(1_000_000_000L / selectedExposureNs.coerceAtLeast(1L))}s"
                applyManualSettings()
            })
        }
        page.addView(shutterBar)
        focusText = makeText("FOCUS: AUTO", 11f, 0xFFE3EAF7.toInt()).apply { gravity = Gravity.START }
        page.addView(focusText)
        focusBar = SeekBar(this).apply {
            max = 100
            setOnSeekBarChangeListener(listener { p ->
                selectedFocusDiopters = minFocusDistance * p / 100f
                focusText.text = "FOCUS: %.2f D".format(selectedFocusDiopters)
                applyManualSettings()
            })
        }
        page.addView(focusBar)

        page.addView(sectionTitle("🎨  COLOR & PROFILES"))
        val settingsButton = Button(this).apply {
            text = "⚙️  OPEN 30 PRO SETTINGS"
            isAllCaps = false
            style3DButton(this)
            setOnClickListener { showSettings() }
        }
        page.addView(settingsButton, buttonParams())
        capabilityText = makeText("DEVICE CAPABILITIES: CHECKING…", 10f, 0xFF91A0BA.toInt()).apply {
            background = roundedPanel(0xFF111827.toInt(), 0xFF27354B.toInt(), 12f)
        }
        page.addView(capabilityText, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(dp(4), dp(6), dp(4), dp(8)) })
        val lutButton = Button(this).apply {
            text = "🎨  IMPORT .CUBE LUT"
            isAllCaps = false
            setOnClickListener { lutPicker.launch(arrayOf("*/*")) }
        }
        style3DButton(lutButton)
        page.addView(lutButton, buttonParams())
        lutText = makeText("LUT: NONE", 10f, 0xFF91A0BA.toInt())
        page.addView(lutText)
        val mathLabButton = Button(this).apply {
            text = "🧮  OPEN .CUBE LUT MATH LAB"
            isAllCaps = false
            style3DButton(this)
            setOnClickListener { showCubeMathLab() }
        }
        page.addView(mathLabButton, buttonParams())

        page.addView(sectionTitle("⏺️  RECORDING"))
        recordButton = Button(this).apply {
            text = "⏺️  START RECORDING"
            isAllCaps = false
            style3DButton(this)
            background = roundedPanel(0xFF8E2638.toInt(), 0xFFE45A70.toInt(), 18f)
            setOnClickListener { if (activeRecording == null) startRecording() else stopRecording() }
        }
        page.addView(recordButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(58)
        ).apply { setMargins(dp(4), dp(8), dp(4), dp(8)) })
        page.addView(makeText("SAVED TO  •  MOVIES / NAGI CAMERA", 9f, 0xFF71809A.toInt()))
        setContentView(scroll)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun roundedPanel(color: Int, stroke: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius.toInt()).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun sectionTitle(value: String) = makeText(value, 10f, 0xFF7F91B1.toInt()).apply {
        gravity = Gravity.START
        typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
        letterSpacing = 0.12f
        setPadding(dp(4), dp(10), dp(4), dp(5))
    }

    private fun listener(action: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) action(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
        override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
    }

    private fun makeText(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(8, 6, 8, 6)
    }

    private fun style3DButton(button: Button) {
        val shape = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF343B50.toInt(), 0xFF151A27.toInt())).apply {
            cornerRadius = 18f
            setStroke(1, 0xFF68799D.toInt())
        }
        button.background = shape
        button.setTextColor(0xFFF4F7FF.toInt())
        button.elevation = 8f
        button.stateListAnimator = null
        button.setPadding(14, 12, 14, 12)
    }

    private fun showSettings() {
        val options = arrayOf(
            "🎨  01  Image Profile / LOG", "🎞️  02  ARRI LogC", "🎞️  03  ARRI LogC3", "🎬  04  Sony S-Log3",
            "🎬  05  Panasonic V-Log", "🎬  06  Canon Log", "🖼️  07  Flat Profile", "🌈  08  Rec.709",
            "🧊  09  Custom .CUBE LUT", "🎚️  10  LUT Intensity", "📐  11  Resolution", "🎞️  12  Frame Rate",
            "📊  13  Video Bitrate", "💾  14  H.264 / H.265", "🎙️  15  Microphone Audio", "🛡️  16  Video Stabilization",
            "🎚️  17  Manual ISO", "⏱️  18  Shutter Speed", "🎯  19  Manual Focus", "⚪  20  White Balance",
            "☀️  21  Exposure Compensation", "🔄  22  Camera Lens Switch", "🔍  23  Digital Zoom",
            "▦  24  Grid Overlay", "📈  25  Histogram", "⚡  26  Zebra Stripes", "🎯  27  Focus Peaking",
            "📏  28  Level Guide", "📁  29  Save Location", "🗂️  30  File Format"
        )
        AlertDialog.Builder(this).setTitle("NAGI • 30 PRO SETTINGS")
            .setItems(options) { _, which ->
                val category = when (which) {
                    in 0..9 -> 0
                    in 10..13 -> 1
                    in 14..15 -> 2
                    in 16..22 -> 3
                    in 23..27 -> 4
                    else -> 5
                }
                openSettingsCategory(category)
            }
            .setNegativeButton("CLOSE", null).show()
    }

    @OptIn(UnstableApi::class)
    private fun openSettingsCategory(category: Int) {
        val prefs = getSharedPreferences("nagi_camera_settings", MODE_PRIVATE)
        val title: String
        val key: String
        val options: Array<String>
        when (category) {
            0 -> { title = "Image Profile & LOG"; key = "profile"; options = arrayOf("Standard / Rec.709", "Flat (display look only)", "ARRI LogC (SDR approximation)", "ARRI LogC3 EI800 (SDR approximation)", "Sony S-Log3 (experimental)", "Panasonic V-Log (experimental)", "Canon Log (experimental)", "Custom .cube LUT") }
            1 -> { title = "Video Resolution & FPS"; key = "video_mode"; options = arrayOf("HD 720p • Auto FPS", "FHD 1080p • Auto FPS", "FHD 1080p • 30 FPS", "FHD 1080p • 60 FPS (if supported)", "4K • if supported") }
            2 -> { title = "Recording & Audio"; key = "audio"; options = arrayOf("Microphone audio", "Video only", "High bitrate (when supported)", "H.264 compatibility", "H.265 efficiency (when supported)") }
            3 -> { title = "Focus & Exposure"; key = "focus_exposure"; options = arrayOf("Auto exposure", "Manual ISO / shutter", "Continuous autofocus", "Manual focus", "Tap to focus (planned)") }
            4 -> { title = "Display & Overlays"; key = "overlays"; options = arrayOf("Grid: Off", "Grid: 3×3", "Grid: Golden ratio", "Histogram (planned)", "Zebra stripes (planned)", "Focus peaking (planned)", "Level guide (planned)") }
            else -> { title = "Storage & File Format"; key = "storage"; options = arrayOf("MP4 video", "JPEG photo (planned)", "RAW / DNG photo (planned)", "Save to Movies/NAGI CAMERA") }
        }
        val current = prefs.getString(key, options[0]) ?: options[0]
        AlertDialog.Builder(this).setTitle(title)
            .setSingleChoiceItems(options, options.indexOf(current).coerceAtLeast(0)) { dialog, which ->
                prefs.edit().putString(key, options[which]).apply()
                if (category == 0) {
                    val profile = options[which]
                    if (which == 7) lutPicker.launch(arrayOf("*/*"))
                    else applyColorProfile(profile)
                }
                toast("Setting saved: " + options[which])
                dialog.dismiss()
            }.setPositiveButton("BACK") { _, _ -> showSettings() }.show()
    }

    private fun buttonParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(4, 2, 4, 2) }

    private fun startCamera() {
        if (isBinding || !hasPermission(Manifest.permission.CAMERA)) return
        isBinding = true
        statusText.text = "CONNECTING CAMERA…"
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                var selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                if (!provider.hasCamera(selector)) {
                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                        CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                    selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                    if (!provider.hasCamera(selector)) error("No compatible camera available.")
                }
                bindSelectedCamera(provider)
            } catch (e: Exception) {
                statusText.text = "CAMERA ERROR"
                capabilityText.text = e.localizedMessage ?: "Camera could not be opened."
                toast("Camera error: ${e.localizedMessage}")
            } finally { isBinding = false }
        }, ContextCompat.getMainExecutor(this))
    }

    @OptIn(UnstableApi::class)
    private fun bindSelectedCamera(provider: ProcessCameraProvider) {
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
        val recorder = Recorder.Builder().setQualitySelector(
            QualitySelector.from(Quality.FHD,
                androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))
        ).build()
        val capture = VideoCapture.withOutput(recorder)
        val stillCapture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .build()
        provider.unbindAll()
        media3Effect?.close()
        media3Effect = Media3Effect(this, CameraEffect.PREVIEW or CameraEffect.VIDEO_CAPTURE,
            ContextCompat.getMainExecutor(this)) { error ->
            runOnUiThread { statusText.text = "COLOR EFFECT ERROR"; toast("GPU effect error: ${error.localizedMessage}") }
        }
        val group = UseCaseGroup.Builder()
            .addUseCase(preview)
            .addUseCase(capture)
            .addUseCase(stillCapture)
            .addEffect(media3Effect!!)
            .build()
        val camera = provider.bindToLifecycle(this, selector, group)
        applyColorProfile(getSharedPreferences("nagi_camera_settings", MODE_PRIVATE)
            .getString("profile", "Standard / Rec.709") ?: "Standard / Rec.709")
        activeCamera = camera
        videoCapture = capture
        imageCapture = stillCapture
        photoButton.isEnabled = true
        updateCapabilities(camera)
        statusText.text = "LIVE PREVIEW • FHD RECORDING PRESET"
        lensButton.text = if (lensFacing == CameraSelector.LENS_FACING_BACK) "◉  REAR • ACTIVE" else "◉  REAR"
        frontLensButton.text = if (lensFacing == CameraSelector.LENS_FACING_FRONT) "◎  FRONT • ACTIVE" else "◎  FRONT"
        val zoom = camera.cameraInfo.zoomState.value
        if (zoom != null) zoomText.text = "ZOOM ${"%.1f".format(zoom.minZoomRatio)}x – ${"%.1f".format(zoom.maxZoomRatio)}x"
    }

    private fun updateCapabilities(camera: Camera) {
        try {
            val info = Camera2CameraInfo.from(camera.cameraInfo)
            val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: intArrayOf()
            manualExposureSupported = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR)
            val raw = caps.contains(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW)
            sensitivityRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            exposureTimeRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            minFocusDistance = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            focusSupported = minFocusDistance > 0f
            val level = info.getCameraCharacteristic(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)
            exposureButton.isEnabled = manualExposureSupported
            isoBar.isEnabled = manualExposureSupported && sensitivityRange != null
            shutterBar.isEnabled = manualExposureSupported && exposureTimeRange != null
            focusBar.isEnabled = focusSupported
            sensitivityRange?.let { selectedIso = (it.lower + it.upper) / 2 }
            exposureTimeRange?.let { selectedExposureNs = it.lower + (it.upper - it.lower) / 10 }
            manualExposureEnabled = false
            selectedFocusDiopters = 0f
            exposureButton.text = "EXPOSURE: AUTO"
            isoText.text = if (manualExposureSupported) "ISO: $selectedIso • MANUAL READY" else "ISO: NOT SUPPORTED"
            shutterText.text = if (manualExposureSupported) "SHUTTER: MANUAL READY" else "SHUTTER: NOT SUPPORTED"
            focusText.text = if (focusSupported) "FOCUS: MANUAL READY" else "FOCUS: AUTO ONLY"
            capabilityText.text = "MANUAL SENSOR: ${if (manualExposureSupported) "YES" else "NO"} • RAW: ${if (raw) "YES" else "NO"}\\nMANUAL FOCUS: ${if (focusSupported) "YES" else "NO"} • CAMERA2: ${level ?: "UNKNOWN"}"
            applyManualSettings()
        } catch (_: Exception) {
            manualExposureSupported = false
            focusSupported = false
            capabilityText.text = "CAMERA2 CAPABILITIES UNAVAILABLE"
        }
    }

    private fun applyManualSettings() {
        val camera = activeCamera ?: return
        try {
            val options = CaptureRequestOptions.Builder()
                .setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE,
                    if (manualExposureEnabled) CameraMetadata.CONTROL_AE_MODE_OFF else CameraMetadata.CONTROL_AE_MODE_ON)
            if (manualExposureEnabled) {
                options.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, selectedIso)
                options.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, selectedExposureNs)
            }
            if (focusSupported) {
                options.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CameraMetadata.CONTROL_AF_MODE_OFF)
                options.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, selectedFocusDiopters)
            }
            Camera2CameraControl.from(camera.cameraControl).setCaptureRequestOptions(options.build())
        } catch (e: Exception) { toast("Could not apply manual controls: ${e.localizedMessage}") }
    }

    private fun selectLens(next: Int) {
        if (activeRecording != null) { toast("Stop recording before switching cameras."); return }
        val provider = cameraProvider ?: run { toast("Camera is still starting."); return }
        val selector = CameraSelector.Builder().requireLensFacing(next).build()
        try {
            if (!provider.hasCamera(selector)) { toast("This lens is unavailable."); return }
            if (lensFacing == next) return
            lensFacing = next
            bindSelectedCamera(provider)
        } catch (e: Exception) { toast("Camera switch failed: ${e.localizedMessage}") }
    }

    private fun importCubeLut(uri: Uri) {
        try {
            val data = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unable to read selected file.")
            val size = validateCube(data)
            lastCubeData = readCubeValues(data)
            lastCubeSize = size
            val folder = File(filesDir, "luts").apply { mkdirs() }
            val output = File(folder, "imported_${System.currentTimeMillis()}.cube")
            output.writeText(data)
            lutText.text = "LUT IMPORTED • ${size}³ • ${output.name}"
            val cube = parseCubeLut(data, size)
            applyLutCube(cube)
            getSharedPreferences("nagi_camera_settings", MODE_PRIVATE).edit()
                .putString("profile", "Custom .cube LUT").apply()
            toast("3D LUT applied to preview and recording.")
        } catch (e: Exception) {
            lutText.text = "LUT IMPORT FAILED"
            toast("Invalid .cube file: ${e.localizedMessage}")
        }
    }

    private fun validateCube(data: String): Int {
        var size: Int? = null
        var rows = 0
        data.lineSequence().forEach { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) return@forEach
            val parts = line.split(Regex("\\s+"))
            when (parts[0].uppercase()) {
                "TITLE", "DOMAIN_MIN", "DOMAIN_MAX" -> Unit
                "LUT_3D_SIZE" -> {
                    size = parts.getOrNull(1)?.toIntOrNull() ?: error("Missing LUT_3D_SIZE.")
                    require(size!! in 2..64) { "Supported 3D LUT size is 2–64." }
                }
                "LUT_1D_SIZE" -> error("Only 3D .cube LUT files are supported.")
                else -> {
                    require(parts.size == 3) { "Unexpected data row." }
                    val rgb = parts.map { it.toFloatOrNull() ?: error("Non-numeric RGB value.") }
                    require(rgb.all { it.isFinite() }) { "Invalid RGB value." }
                    rows++
                }
            }
        }
        val n = size ?: error("LUT_3D_SIZE header not found.")
        require(rows == n * n * n) { "Expected ${n * n * n} RGB rows, found $rows." }
        return n
    }

    private fun readCubeValues(data: String): List<FloatArray> =
        data.lineSequence().mapNotNull { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) null else {
                val p = line.split(Regex("\\s+"))
                if (p.size == 3 && p.all { it.toFloatOrNull()?.isFinite() == true })
                    FloatArray(3) { p[it].toFloat() } else null
            }
        }.toList()

    private fun showCubeMathLab() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        val summary = makeText("", 12f, 0xFFE3EAF7.toInt()).apply { gravity = Gravity.START }
        val sample = makeText("", 13f, 0xFF65E6B2.toInt()).apply {
            gravity = Gravity.START
            background = roundedPanel(0xFF111827.toInt(), 0xFF27354B.toInt(), 12f)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val labels = listOf("RED", "GREEN", "BLUE")
        val values = intArrayOf(128, 128, 128)
        val valueLabels = mutableListOf<TextView>()
        fun update() {
            val input = values.map { it / 255f }
            val size = lastCubeSize
            val lut = lastCubeData
            val output = if (lut != null && size >= 2) {
                val ri = (input[0] * (size - 1)).roundToInt().coerceIn(0, size - 1)
                val gi = (input[1] * (size - 1)).roundToInt().coerceIn(0, size - 1)
                val bi = (input[2] * (size - 1)).roundToInt().coerceIn(0, size - 1)
                lut[(ri * size * size) + (gi * size) + bi]
            } else null
            summary.text = if (lut == null) {
                "NO .CUBE LOADED\nImport a 3D .cube file to inspect its sampled math."
            } else {
                "LOADED 3D LUT • ${size}³\nEntries: ${lut.size} • RGB domain: 0–1"
            }
            sample.text = buildString {
                append("INPUT RGB\nR ${values[0]}  G ${values[1]}  B ${values[2]}\n")
                append("NORMALIZED\n")
                append(input.joinToString("  ") { "%.4f".format(it) })
                append("\n\n")
                if (output != null) {
                    append("NEAREST GRID OUTPUT\n")
                    append(output.joinToString("  ") { "%.4f".format(it.coerceIn(0f, 1f)) })
                    append("\n\n8-BIT OUTPUT\n")
                    append(output.joinToString("  ") { (it.coerceIn(0f, 1f) * 255f).roundToInt().toString() })
                } else append("OUTPUT\nImport a .cube LUT to sample output.")
                append("\n\nNearest-grid sample for inspection; GPU preview applies the full LUT.")
            }
        }
        root.addView(summary)
        labels.forEachIndexed { index, label ->
            val labelView = makeText("$label • 128", 10f, 0xFF91A0BA.toInt()).apply { gravity = Gravity.START }
            valueLabels.add(labelView)
            root.addView(labelView)
            root.addView(SeekBar(this).apply {
                max = 255
                progress = values[index]
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        values[index] = progress
                        valueLabels[index].text = "$label • $progress"
                        update()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            })
        }
        root.addView(sample, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        update()
        AlertDialog.Builder(this).setTitle("NAGI • .CUBE LUT MATH LAB")
            .setView(ScrollView(this).apply { addView(root) })
            .setPositiveButton("DONE", null)
            .setNeutralButton("IMPORT .CUBE") { _, _ -> lutPicker.launch(arrayOf("*/*")) }
            .show()
    }

    private fun srgbToLinear(value: Float): Float {
        val v = value.coerceIn(0f, 1f)
        return if (v <= 0.04045f) v / 12.92f else Math.pow(((v + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    }

    // ARRI LogC3 EI 800 encoding constants. Input is derived from the app's
    // SDR YUV image, not sensor-linear RAW; this is therefore a preview/record
    // transform approximation, not native camera LogC3 acquisition.
    private fun encodeLogC3Ei800(linear: Float): Float {
        val x = linear.coerceAtLeast(0f)
        val cut = 0.010591f
        return if (x > cut) {
            (0.247190f * (ln(5.555556f * x + 0.052272f) / ln(10f)) + 0.385537f)
        } else {
            5.367655f * x + 0.092809f
        }
    }

    @OptIn(UnstableApi::class)
    private fun applyColorProfile(profile: String) {
        val n = 33
        val cube = Array(n) { Array(n) { IntArray(n) } }
        for (r in 0 until n) for (g in 0 until n) for (b in 0 until n) {
            val rr = r.toFloat() / (n - 1)
            val gg = g.toFloat() / (n - 1)
            val bb = b.toFloat() / (n - 1)
            fun curve(v: Float): Float {
                val linear = srgbToLinear(v)
                return when {
                    profile.contains("LogC3", true) ->
                        encodeLogC3Ei800(linear).coerceIn(0f, 1f)
                    profile.contains("LogC", true) ->
                        (ln(1f + 9f * linear) / ln(10f)).coerceIn(0f, 1f)
                    profile.contains("S-Log3", true) ->
                        (ln(1f + 8f * linear) / ln(9f)).coerceIn(0f, 1f)
                    profile.contains("V-Log", true) ->
                        (ln(1f + 7f * linear) / ln(8f)).coerceIn(0f, 1f)
                    profile.contains("Canon Log", true) ->
                        (ln(1f + 6f * linear) / ln(7f)).coerceIn(0f, 1f)
                    profile.contains("Flat", true) -> (0.18f + 0.64f * v).coerceIn(0f, 1f)
                    else -> v
                }
            }
            cube[r][g][b] = Color.rgb(
                (curve(rr) * 255).roundToInt(),
                (curve(gg) * 255).roundToInt(),
                (curve(bb) * 255).roundToInt()
            )
        }
        applyLutCube(cube)
        statusText.text = "LIVE • $profile • GPU COLOR PIPELINE"
    }

    @OptIn(UnstableApi::class)
    private fun applyLutCube(cube: Array<Array<IntArray>>) {
        val effect = media3Effect ?: run {
            toast("Camera GPU pipeline is starting. Profile will apply when camera is ready.")
            return
        }
        val lut = SingleColorLut.createFromCube(cube)
        val old = activeLut
        activeLut = lut
        effect.setEffects(listOf(lut as Effect))
        if (old != null) retiredLuts.add(old)
    }

    private fun parseCubeLut(data: String, size: Int): Array<Array<IntArray>> {
        val values = data.lineSequence().mapNotNull { raw ->
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) null else {
                val parts = line.split(Regex("\\s+"))
                if (parts.size == 3 && parts.all { it.toFloatOrNull() != null }) {
                    parts.map { it.toFloat() }
                } else null
            }
        }.toList()
        require(values.size == size * size * size) { "LUT data row count changed." }
        val cube = Array(size) { Array(size) { IntArray(size) } }
        var index = 0
        for (r in 0 until size) for (g in 0 until size) for (b in 0 until size) {
            val v = values[index++]
            fun channel(x: Float) = (x.coerceIn(0f, 1f) * 255f).roundToInt()
            cube[r][g][b] = Color.rgb(channel(v[0]), channel(v[1]), channel(v[2]))
        }
        return cube
    }

    private fun takePhoto() {
        val capture = imageCapture ?: run {
            toast("Camera is not ready.")
            return
        }
        photoButton.isEnabled = false
        photoButton.text = "CAPTURING…"
        val name = "NAGI_${System.currentTimeMillis()}.jpg"
        val outputOptions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/NAGI CAMERA")
            }
            ImageCapture.OutputFileOptions.Builder(
                contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
            ).build()
        } else {
            val folder = File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "NAGI CAMERA")
                .apply { mkdirs() }
            ImageCapture.OutputFileOptions.Builder(File(folder, name)).build()
        }

        capture.takePicture(outputOptions, ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    photoButton.isEnabled = true
                    photoButton.text = "📸  TAKE PHOTO • JPEG"
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        toast("Photo saved to Pictures/NAGI CAMERA")
                    } else {
                        toast("Photo saved in app Pictures/NAGI CAMERA")
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    photoButton.isEnabled = true
                    photoButton.text = "📸  TAKE PHOTO • JPEG"
                    toast("Photo capture failed: ${exception.localizedMessage}")
                }
            })
    }

    private fun startRecording() {
        if (videoCapture == null) { toast("Camera is not ready."); return }
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else startRecordingInternal(true)
    }

    private fun startRecordingInternal(withAudio: Boolean) {
        val capture = videoCapture ?: run { toast("Camera is not ready."); return }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "NAGI_${System.currentTimeMillis()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/NAGI CAMERA")
        }
        val output = MediaStoreOutputOptions.Builder(contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(values).build()
        var pending = capture.output.prepareRecording(this, output)
        if (withAudio && hasPermission(Manifest.permission.RECORD_AUDIO)) pending = pending.withAudioEnabled()
        else toast("Recording video without microphone audio.")
        recordButton.isEnabled = false
        activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    recordButton.isEnabled = true
                    recordButton.text = "■ STOP RECORDING"
                    statusText.text = "RECORDING • KEEP APP IN FOREGROUND"
                }
                is VideoRecordEvent.Status -> {
                    val sec = event.recordingStats.recordedDurationNanos / 1_000_000_000
                    statusText.text = "REC • %02d:%02d".format(sec / 60, sec % 60)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    recordButton.isEnabled = true
                    recordButton.text = "● START RECORDING"
                    statusText.text = if (event.hasError()) "RECORDING ERROR" else "SAVED • MOVIES/NAGI CAMERA"
                    if (event.hasError()) toast("Recording failed: ${event.error}")
                    else toast("Video saved to Movies/NAGI CAMERA")
                }
            }
        }
    }

    private fun stopRecording() {
        activeRecording?.stop()
        recordButton.isEnabled = false
        recordButton.text = "SAVING…"
    }

    override fun onStop() {
        super.onStop()
        activeRecording?.stop()
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        media3Effect?.close()
        activeLut?.release()
        retiredLuts.forEach { runCatching { it.release() } }
        super.onDestroy()
    }

    private fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
