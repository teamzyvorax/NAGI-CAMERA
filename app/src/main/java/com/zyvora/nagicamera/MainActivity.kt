package com.zyvora.nagicamera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.os.Bundle
import android.provider.MediaStore
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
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
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private lateinit var previewView: PreviewView
    private lateinit var recordButton: Button
    private lateinit var statusText: TextView
    private lateinit var capabilityText: TextView
    private lateinit var lensButton: Button
    private lateinit var zoomBar: SeekBar
    private lateinit var zoomText: TextView

    private var cameraProvider: ProcessCameraProvider? = null
    private var activeCamera: Camera? = null
    private var lensFacing = CameraSelector.LENS_FACING_BACK
    private var videoCapture: VideoCapture<Recorder>? = null
    private var activeRecording: Recording? = null
    private var isBinding = false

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildCameraUi()
        requestCameraPermissionIfNeeded()
    }

    private fun requestCameraPermissionIfNeeded() {
        if (hasPermission(Manifest.permission.CAMERA)) {
            previewView.post { startCamera() }
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun buildCameraUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF08090D.toInt())
            setPadding(12, 8, 12, 8)
        }

        val header = TextView(this).apply {
            text = "NAGI CAMERA  •  CINEMA"
            textSize = 18f
            setTextColor(0xFFFFFFFF.toInt())
            gravity = Gravity.CENTER
            setPadding(8, 14, 8, 14)
        }
        root.addView(header)

        previewView = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
            keepScreenOn = true
        }
        root.addView(previewView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        statusText = makeText("CAMERA WAITING", 12f, 0xFFB8C0D4.toInt())
        root.addView(statusText)

        capabilityText = makeText("DEVICE CAPABILITIES: CHECKING…", 11f, 0xFF8E9AAF.toInt())
        root.addView(capabilityText)

        lensButton = Button(this).apply {
            text = "SWITCH CAMERA"
            isAllCaps = false
            setOnClickListener { switchCamera() }
        }
        root.addView(lensButton, fullWidthButtonParams())

        zoomText = makeText("ZOOM  1.0x", 12f, 0xFFFFFFFF.toInt())
        root.addView(zoomText)
        zoomBar = SeekBar(this).apply {
            max = 100
            progress = 0
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val state = activeCamera?.cameraInfo?.zoomState?.value ?: return
                    val ratio = state.minZoomRatio +
                        (state.maxZoomRatio - state.minZoomRatio) * (progress / 100f)
                    activeCamera?.cameraControl?.setZoomRatio(ratio)
                    zoomText.text = "ZOOM  %.1fx".format(ratio)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        root.addView(zoomBar)

        recordButton = Button(this).apply {
            text = "●  START RECORDING"
            isAllCaps = false
            setOnClickListener {
                if (activeRecording == null) startRecording() else stopRecording()
            }
        }
        root.addView(recordButton, fullWidthButtonParams())
        setContentView(root)
    }

    private fun makeText(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
        setPadding(8, 8, 8, 8)
    }

    private fun fullWidthButtonParams() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(4, 5, 4, 5) }

    private fun startCamera() {
        if (isBinding || !hasPermission(Manifest.permission.CAMERA)) return
        isBinding = true
        statusText.text = "CONNECTING CAMERA…"
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                cameraProvider = provider
                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()
                if (!provider.hasCamera(selector)) {
                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                        CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                    val alternate = CameraSelector.Builder().requireLensFacing(lensFacing).build()
                    if (!provider.hasCamera(alternate)) {
                        throw IllegalStateException("No compatible camera is available.")
                    }
                }
                bindSelectedCamera(provider)
            } catch (error: Exception) {
                activeCamera = null
                videoCapture = null
                statusText.text = "CAMERA ERROR"
                capabilityText.text = error.localizedMessage ?: "Camera could not be opened."
                toast("Camera error: ${error.localizedMessage}")
            } finally {
                isBinding = false
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindSelectedCamera(provider: ProcessCameraProvider) {
        val selector = CameraSelector.Builder().requireLensFacing(lensFacing).build()
        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        val recorder = Recorder.Builder()
            .setQualitySelector(
                QualitySelector.from(
                    Quality.FHD,
                    androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                )
            )
            .build()
        val captureUseCase = VideoCapture.withOutput(recorder)

        provider.unbindAll()
        val boundCamera = provider.bindToLifecycle(
            this, selector, preview, captureUseCase
        )
        activeCamera = boundCamera
        videoCapture = captureUseCase
        updateCapabilityReport(boundCamera)
        statusText.text = "LIVE PREVIEW  •  FHD RECORDING PRESET"
        lensButton.text = if (lensFacing == CameraSelector.LENS_FACING_BACK)
            "REAR CAMERA  •  TAP TO SWITCH" else "FRONT CAMERA  •  TAP TO SWITCH"
        updateZoomRange()
    }

    private fun updateCapabilityReport(camera: Camera) {
        try {
            val info = Camera2CameraInfo.from(camera.cameraInfo)
            val capabilities = info.getCameraCharacteristic(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES
            )?.toSet().orEmpty()
            val manualSensor = capabilities.contains(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR
            )
            val raw = capabilities.contains(
                CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_RAW
            )
            val minFocus = info.getCameraCharacteristic(
                CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE
            )
            val hardwareLevel = info.getCameraCharacteristic(
                CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL
            )
            val manualText = if (manualSensor) "MANUAL SENSOR: YES" else "MANUAL SENSOR: NO"
            val rawText = if (raw) "RAW: YES" else "RAW: NO"
            val focusText = if (minFocus != null && minFocus > 0f)
                "MANUAL FOCUS: HARDWARE CAPABLE" else "MANUAL FOCUS: NOT REPORTED"
            capabilityText.text =
                "$manualText  •  $rawText\n$focusText  •  CAMERA2 LEVEL: ${hardwareLevel ?: "UNKNOWN"}"
        } catch (_: Exception) {
            capabilityText.text = "CAMERA2 CAPABILITIES UNAVAILABLE ON THIS CAMERA"
        }
    }

    private fun updateZoomRange() {
        val state = activeCamera?.cameraInfo?.zoomState?.value ?: return
        zoomBar.progress = 0
        zoomText.text = "ZOOM  ${"%.1f".format(state.minZoomRatio)}x – ${"%.1f".format(state.maxZoomRatio)}x"
    }

    private fun switchCamera() {
        if (activeRecording != null) {
            toast("Stop recording before switching cameras.")
            return
        }
        val provider = cameraProvider
        if (provider == null) {
            toast("Camera is still starting.")
            return
        }
        val nextFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
            CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        val selector = CameraSelector.Builder().requireLensFacing(nextFacing).build()
        try {
            if (!provider.hasCamera(selector)) {
                toast("This lens is not available on this device.")
                return
            }
            lensFacing = nextFacing
            bindSelectedCamera(provider)
        } catch (error: Exception) {
            toast("Could not switch camera: ${error.localizedMessage}")
        }
    }

    private fun startRecording() {
        if (videoCapture == null) {
            toast("Camera is not ready yet.")
            return
        }
        if (!hasPermission(Manifest.permission.RECORD_AUDIO)) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        startRecordingInternal(withAudio = true)
    }

    private fun startRecordingInternal(withAudio: Boolean) {
        val capture = videoCapture ?: run {
            toast("Camera is not ready yet.")
            return
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "NAGI_${System.currentTimeMillis()}")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/NAGI CAMERA")
        }
        val output = MediaStoreOutputOptions.Builder(
            contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        ).setContentValues(values).build()

        var pending = capture.output.prepareRecording(this, output)
        if (withAudio && hasPermission(Manifest.permission.RECORD_AUDIO)) {
            pending = pending.withAudioEnabled()
        } else {
            toast("Microphone permission denied. Recording video without audio.")
        }

        recordButton.isEnabled = false
        activeRecording = pending.start(ContextCompat.getMainExecutor(this)) { event ->
            when (event) {
                is VideoRecordEvent.Start -> {
                    recordButton.isEnabled = true
                    recordButton.text = "■  STOP RECORDING"
                    statusText.text = "RECORDING  •  KEEP APP IN FOREGROUND"
                }
                is VideoRecordEvent.Status -> {
                    val seconds = event.recordingStats.recordedDurationNanos / 1_000_000_000
                    statusText.text = "REC  •  %02d:%02d".format(seconds / 60, seconds % 60)
                }
                is VideoRecordEvent.Finalize -> {
                    activeRecording = null
                    recordButton.isEnabled = true
                    recordButton.text = "●  START RECORDING"
                    statusText.text = if (event.hasError())
                        "RECORDING ERROR" else "SAVED  •  MOVIES/NAGI CAMERA"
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
        if (activeRecording != null) {
            activeRecording?.stop()
        }
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun toast(message: String) =
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
}
