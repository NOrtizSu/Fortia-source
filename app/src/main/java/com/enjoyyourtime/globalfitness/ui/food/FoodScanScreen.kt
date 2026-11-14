package com.enjoyyourtime.globalfitness.ui.food

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.accessibility.AccessibilityManager
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.TorchState
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.enjoyyourtime.globalfitness.R
import com.enjoyyourtime.globalfitness.food.barcode.BarcodeReader
import com.enjoyyourtime.globalfitness.food.barcode.LiveFrame
import com.enjoyyourtime.globalfitness.food.barcode.LiveScan
import com.enjoyyourtime.globalfitness.food.barcode.LiveScanConfirmer
import com.enjoyyourtime.globalfitness.food.barcode.LiveScanEvent
import com.enjoyyourtime.globalfitness.food.barcode.LiveScanState
import com.enjoyyourtime.globalfitness.ui.CameraAccess
import com.enjoyyourtime.globalfitness.ui.CameraStep
import com.enjoyyourtime.globalfitness.ui.components.AppIcons
import com.enjoyyourtime.globalfitness.ui.components.LocalAppSnackbar
import com.enjoyyourtime.globalfitness.ui.rememberCameraPermissionRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

private const val TAG = "FoodScan"

/** With TalkBack on, how long "Barcode read: …" stays before the product's page opens (so it is heard). */
private const val READ_ANNOUNCE_MS = 1_500L

/**
 * The live barcode scanner: the camera preview with a framing guide; each frame is read on the phone
 * (ZXing, off the main thread, only the latest frame kept, nothing saved or sent) and a code is taken
 * once [LiveScanConfirmer] accepts it. Then a haptic tick and [onBarcode] (the barcode page, the same
 * look-up as a barcode photo). The camera runs only while the page is resumed. The other ways stay:
 * a barcode photo (the camera app or the gallery) and typing the number.
 */
@Composable
fun FoodScanScreen(onBarcode: () -> Unit, onBack: () -> Unit) {
    val vm = foodViewModel()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    val snackbar = LocalAppSnackbar.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    // Saved across a rotation: the permission was asked on this visit, and how it was refused.
    var asked by rememberSaveable { mutableStateOf(false) }
    var deniedForever by rememberSaveable { mutableStateOf(false) }
    // The code taken, so that a rotation during the haptic tick or TalkBack's announcement still looks it up.
    var readCode by rememberSaveable { mutableStateOf<String?>(null) }
    var state by remember { mutableStateOf(LiveScan.initial(CameraAccess.granted(context), asked, deniedForever, readCode)) }
    fun dispatch(event: LiveScanEvent) {
        val s = LiveScan.reduce(state, event)
        state = s
        when (s) {
            is LiveScanState.Denied -> deniedForever = s.forever
            is LiveScanState.Read -> readCode = s.code
            else -> Unit
        }
    }

    val request = rememberCameraPermissionRequest { step ->
        dispatch(LiveScanEvent.Permission(granted = step == CameraStep.OPEN, canAskAgain = step != CameraStep.BLOCKED))
    }
    val ask = {
        asked = true
        request()
    }
    // Asked as the scanner opens (the page explains why behind Android's dialog), once per visit.
    LaunchedEffect(Unit) { if (state == LiveScanState.Asking) ask() }

    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        // Back from the system settings: allowed there (or taken away) while the page was away.
        val granted = CameraAccess.granted(context)
        val s = state
        if (granted && s is LiveScanState.Denied) dispatch(LiveScanEvent.Permission(granted = true, canAskAgain = true))
        // Taken away in the settings: Android shows its dialog again, so "Allow camera" (not the settings).
        if (!granted && LiveScan.wantsCamera(s)) dispatch(LiveScanEvent.Permission(granted = false, canAskAgain = true))
        onPauseOrDispose {
            resumed = false
            dispatch(LiveScanEvent.Paused)
        }
    }

    var typing by rememberSaveable { mutableStateOf(false) }
    // The flashlight the user wants (kept for the next camera session) and the one the camera reports.
    var torchWanted by rememberSaveable { mutableStateOf(false) }
    var torchOn by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val onAccepted by rememberUpdatedState { code: String -> dispatch(LiveScanEvent.Accepted(code)) }
    val onCameraState by rememberUpdatedState { s: CameraState ->
        when {
            s.type == CameraState.Type.OPEN -> {
                dispatch(LiveScanEvent.CameraOpen)
                // The flashlight goes off whenever the camera closes: on again if it was wanted.
                camera?.takeIf { torchWanted && it.cameraInfo.hasFlashUnit() }?.cameraControl?.enableTorch(true)
            }
            s.error != null -> {
                Log.w(TAG, "Camera error ${s.error?.code} (${s.type})")
                dispatch(LiveScanEvent.CameraError)
            }
        }
    }

    // The camera: bound while the page is resumed and can read (not while the number is typed), released otherwise.
    val wanted = resumed && !typing && LiveScan.wantsCamera(state)
    LaunchedEffect(wanted, attempt) {
        if (!wanted) return@LaunchedEffect
        val executor = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val aspect = AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
        val rotation = view.display?.rotation ?: Surface.ROTATION_0
        val preview = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(aspect).build())
            .setTargetRotation(rotation)
            .build()
        preview.setSurfaceProvider { request -> surfaceRequest = request }
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(aspect)
                    // Enough pixels for the bars at a hand's distance, few enough to read several frames a second.
                    .setResolutionStrategy(ResolutionStrategy(android.util.Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setTargetRotation(rotation)
            .build()
        analysis.setAnalyzer(executor, BarcodeFrames(LiveScanConfirmer()) { code -> main.execute { onAccepted(code) } })
        val observer = Observer<CameraState> { onCameraState(it) }
        val torchObserver = Observer<Int> { torchOn = it == TorchState.ON }
        // A 180° turn (landscape to reverse landscape) does not recreate the activity: the use cases follow
        // the display's rotation (CameraX "use case rotations", unlocked orientation: a DisplayListener).
        val displays = context.getSystemService(DisplayManager::class.java)
        val displayListener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit

            override fun onDisplayRemoved(displayId: Int) = Unit

            override fun onDisplayChanged(displayId: Int) {
                val display = view.display ?: return
                if (display.displayId != displayId) return
                preview.targetRotation = display.rotation
                analysis.targetRotation = display.rotation
            }
        }
        displays?.registerDisplayListener(displayListener, Handler(Looper.getMainLooper()))
        var provider: ProcessCameraProvider? = null
        var bound: Camera? = null
        try {
            val p = ProcessCameraProvider.awaitInstance(context)
            provider = p
            val selector = when {
                p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                else -> null
            }
            if (selector == null) {
                Log.w(TAG, "No camera to scan with")
                dispatch(LiveScanEvent.CameraError)
            } else {
                val c = p.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                bound = c
                camera = c
                c.cameraInfo.cameraState.observe(lifecycleOwner, observer)
                c.cameraInfo.torchState.observe(lifecycleOwner, torchObserver)
            }
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not available, in use, or refused by the system: the page says so and offers the other ways.
            Log.w(TAG, "The camera could not start", e)
            dispatch(LiveScanEvent.CameraError)
            awaitCancellation()
        } finally {
            displays?.unregisterDisplayListener(displayListener)
            bound?.cameraInfo?.cameraState?.removeObserver(observer)
            bound?.cameraInfo?.torchState?.removeObserver(torchObserver)
            torchOn = false
            analysis.clearAnalyzer()
            provider?.unbind(preview, analysis)
            executor.shutdown()
            camera = null
            surfaceRequest = null
        }
    }

    // A code accepted: a haptic tick, then the same look-up as a barcode photo (the barcode page).
    val read = state as? LiveScanState.Read
    LaunchedEffect(read) {
        val code = read?.code ?: return@LaunchedEffect
        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        if (talkBackOn(context)) delay(READ_ANNOUNCE_MS)
        vm.onBarcodeScanned(code)
        onBarcode()
    }

    val unavailable = stringResource(R.string.foodlog_camera_unavailable)
    val photo = rememberImageLauncher(
        vm.cameraTarget,
        onImage = { uri, fromCamera ->
            vm.onBarcodePhoto(uri, fromCamera)
            onBarcode()
        },
        onUnavailable = { scope.launch { snackbar.showSnackbar(unavailable) } },
    )
    val takePhoto = { if (photo.canTakePhoto) photo.takePhoto() else photo.pickPhoto() }
    val typeNumber = { typing = true }

    FoodSubPage(title = stringResource(R.string.foodlog_scan_title), onBack = onBack) { padding ->
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                // Landscape: the cutout and the navigation bar may sit at a side.
                .windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        ) {
            val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
            val viewfinder: @Composable (Modifier) -> Unit = { m ->
                Viewfinder(
                    state = state,
                    request = surfaceRequest,
                    hasFlash = hasFlash,
                    torch = torchOn,
                    onTorch = { on ->
                        torchWanted = on
                        camera?.cameraControl?.enableTorch(on)
                    },
                    modifier = m,
                )
            }
            val controls: @Composable (Modifier) -> Unit = { m ->
                Controls(
                    state = state,
                    canTakePhoto = photo.canTakePhoto,
                    onAllow = ask,
                    onSettings = { CameraAccess.openAppSettings(context) },
                    onRetry = {
                        dispatch(LiveScanEvent.Retry)
                        attempt++
                    },
                    onPhoto = takePhoto,
                    onGallery = photo.pickPhoto,
                    onType = typeNumber,
                    modifier = m,
                )
            }
            val controlsMax = maxHeight * 0.55f
            if (maxWidth > maxHeight) {
                Row(Modifier.fillMaxSize().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    viewfinder(Modifier.weight(1f).fillMaxHeight())
                    controls(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    viewfinder(Modifier.fillMaxWidth().weight(1f))
                    // At a large font the texts and buttons scroll; the preview keeps the rest.
                    controls(Modifier.fillMaxWidth().heightIn(max = controlsMax))
                }
            }
        }
    }

    if (typing) {
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(stringResource(R.string.foodlog_scan_type)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TypeCode(
                        onSubmit = { code ->
                            typing = false
                            vm.onBarcodeScanned(code)
                            onBarcode()
                        },
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { typing = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

private fun talkBackOn(context: Context): Boolean =
    context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true

/** The preview with the framing guide (and the flashlight switch when the camera has a flash). */
@Composable
private fun Viewfinder(
    state: LiveScanState,
    request: SurfaceRequest?,
    hasFlash: Boolean,
    torch: Boolean,
    onTorch: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val live = LiveScan.wantsCamera(state) || state is LiveScanState.Read
    val description = stringResource(R.string.foodlog_scan_camera_view)
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (live) Color.Black else MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (live) {
            Box(Modifier.fillMaxSize().semantics { contentDescription = description }) {
                if (request != null) CameraXViewfinder(surfaceRequest = request, modifier = Modifier.fillMaxSize())
                FramingGuide(Modifier.fillMaxSize())
            }
            if (state == LiveScanState.Starting) CircularProgressIndicator(color = Color.White)
            if (hasFlash) {
                FilledIconToggleButton(
                    checked = torch,
                    onCheckedChange = onTorch,
                    colors = IconButtonDefaults.filledIconToggleButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.55f),
                        contentColor = Color.White,
                        checkedContainerColor = Color.White,
                        checkedContentColor = Color.Black,
                    ),
                    modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(48.dp),
                ) {
                    Icon(if (torch) AppIcons.FlashOn else AppIcons.FlashOff, contentDescription = stringResource(R.string.foodlog_scan_torch))
                }
            }
        } else {
            Icon(AppIcons.Barcode, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(64.dp))
        }
    }
}

/** A wide frame in the middle (where the bars go), the rest dimmed. Decorative: the page's text says it. */
@Composable
private fun FramingGuide(modifier: Modifier) {
    Canvas(modifier) {
        val frameWidth = size.width * 0.8f
        val frameHeight = minOf(frameWidth * 0.5f, size.height * 0.6f)
        val topLeft = Offset((size.width - frameWidth) / 2, (size.height - frameHeight) / 2)
        val corner = CornerRadius(16.dp.toPx())
        val frame = RoundRect(topLeft.x, topLeft.y, topLeft.x + frameWidth, topLeft.y + frameHeight, corner)
        val scrim = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(androidx.compose.ui.geometry.Rect(Offset.Zero, size))
            addRoundRect(frame)
        }
        drawPath(scrim, Color.Black.copy(alpha = 0.45f))
        drawRoundRect(Color.White, topLeft, Size(frameWidth, frameHeight), corner, style = Stroke(width = 3.dp.toPx()))
    }
}

/** What the scanner is doing (announced by TalkBack as it changes) and the other ways to add the product. */
@Composable
private fun Controls(
    state: LiveScanState,
    canTakePhoto: Boolean,
    onAllow: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onPhoto: () -> Unit,
    onGallery: () -> Unit,
    onType: () -> Unit,
    modifier: Modifier,
) {
    val (title, text) = when (state) {
        LiveScanState.Asking -> stringResource(R.string.foodlog_scan_permission) to stringResource(R.string.foodlog_scan_permission_text)
        is LiveScanState.Denied -> if (state.forever) {
            stringResource(R.string.foodlog_scan_blocked) to stringResource(R.string.foodlog_scan_blocked_text)
        } else {
            stringResource(R.string.foodlog_scan_permission) to stringResource(R.string.foodlog_scan_denied_text)
        }
        LiveScanState.Starting -> stringResource(R.string.foodlog_scan_starting) to null
        LiveScanState.Scanning -> stringResource(R.string.foodlog_scan_point) to stringResource(R.string.foodlog_scan_point_text)
        LiveScanState.Failed -> stringResource(R.string.foodlog_scan_failed) to stringResource(R.string.foodlog_scan_failed_text)
        is LiveScanState.Read -> stringResource(R.string.foodlog_scan_read, state.code) to null
    }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(
            Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (text != null) FoodSupporting(text)
        }
        if (state !is LiveScanState.Read) ScanWays(state, canTakePhoto, onAllow, onSettings, onRetry, onPhoto, onGallery, onType)
    }
}

/** The buttons under the status: allow the camera (or the settings), retry, a barcode photo, the number. */
@Composable
private fun ScanWays(
    state: LiveScanState,
    canTakePhoto: Boolean,
    onAllow: () -> Unit,
    onSettings: () -> Unit,
    onRetry: () -> Unit,
    onPhoto: () -> Unit,
    onGallery: () -> Unit,
    onType: () -> Unit,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val button = Modifier.heightIn(min = 48.dp)
        when (state) {
            LiveScanState.Asking, is LiveScanState.Denied -> {
                // Without the permission the camera app cannot open either: the gallery instead of a photo.
                if (state is LiveScanState.Denied && state.forever) {
                    Button(onClick = onSettings, modifier = button) { Text(stringResource(R.string.foodlog_scan_settings)) }
                } else {
                    Button(onClick = onAllow, modifier = button) { Text(stringResource(R.string.foodlog_scan_allow)) }
                }
                OutlinedButton(onClick = onGallery, modifier = button) { Text(stringResource(R.string.foodlog_add_barcode_gallery)) }
            }
            LiveScanState.Failed -> {
                Button(onClick = onRetry, modifier = button) { Text(stringResource(R.string.action_retry)) }
                OutlinedButton(onClick = onPhoto, modifier = button) {
                    Text(stringResource(if (canTakePhoto) R.string.foodlog_scan_photo else R.string.foodlog_add_barcode_gallery))
                }
            }
            else -> OutlinedButton(onClick = onPhoto, modifier = button) {
                Text(stringResource(if (canTakePhoto) R.string.foodlog_scan_photo else R.string.foodlog_add_barcode_gallery))
            }
        }
        OutlinedButton(onClick = onType, modifier = button) { Text(stringResource(R.string.foodlog_scan_type)) }
    }
}

/**
 * Reads each camera frame's luminance (Y plane) with ZXing on the analysis thread; [onCode] gets the
 * code [confirmer] accepts (once). An odd frame reads as none; every frame is closed at once.
 */
private class BarcodeFrames(private val confirmer: LiveScanConfirmer, private val onCode: (String) -> Unit) : ImageAnalysis.Analyzer {
    // Kept from frame to frame of one camera session: the cropped grey image and the reader.
    private var grey: ByteArray? = null
    private val reader = BarcodeReader.Session()

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes[0]
            // The crop is read straight from the camera's buffer (no copy of the whole plane).
            val frame = LiveFrame.upright(plane.buffer, image.width, image.height, plane.rowStride, plane.pixelStride, image.imageInfo.rotationDegrees, into = grey)
            grey = frame.data
            val code = try {
                reader.decode(frame.data, frame.width, frame.height)
            } catch (e: Exception) {
                null
            }
            confirmer.offer(code)?.let(onCode)
        } catch (e: Exception) {
            Log.w(TAG, "Could not read a camera frame", e)
        } finally {
            image.close()
        }
    }
}
