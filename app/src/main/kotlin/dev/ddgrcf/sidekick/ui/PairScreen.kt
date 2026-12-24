package dev.ddgrcf.sidekick.ui

import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.i18n.tr
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import android.annotation.SuppressLint
import android.util.Size as AndroidSize
import android.view.MotionEvent
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.TimeUnit
import com.google.zxing.common.GlobalHistogramBinarizer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import dev.ddgrcf.sidekick.ui.theme.SidekickThemeExtras
import dev.ddgrcf.sidekick.vm.PairViewModel
import java.util.concurrent.Executors
import kotlinx.coroutines.delay

@Composable
fun PairScreen(
    vm: PairViewModel,
    onBack: () -> Unit,
    onPaired: () -> Unit,
) {
    val status by vm.status.collectAsStateWithLifecycle()
    val isError by vm.isError.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val paired by vm.pairedSuccess.collectAsStateWithLifecycle()

    LaunchedEffect(paired) {
        if (paired) {
            vm.consumePairedSuccess()
            onPaired()
        }
    }

    PairContent(
        status = status,
        isError = isError,
        busy = busy,
        paired = paired,
        onBack = onBack,
        onPairQrJson = vm::pairWithQrJson,
        onPairManualCode = vm::pairWithManualCode,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairContent(
    status: String?,
    isError: Boolean,
    busy: Boolean,
    paired: Boolean,
    onBack: () -> Unit,
    onPairQrJson: (String) -> Unit,
    onPairManualCode: (String, String) -> Unit,
    isDemo: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkCamPerm(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var hasCameraPerm by remember { mutableStateOf(checkCamPerm()) }
    var manualMode by rememberSaveable { mutableStateOf(false) }
    var userCode by rememberSaveable { mutableStateOf("") }
    var pskText by rememberSaveable { mutableStateOf("") }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
        if (!granted) {
            manualMode = true
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = checkCamPerm()
                if (granted && !hasCameraPerm) {
                    hasCameraPerm = true
                    manualMode = false
                } else {
                    hasCameraPerm = granted
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(tr(R.string.docklet_add_computer))
                        if (isDemo) DemoTag()
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = tr(R.string.docklet_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (hasCameraPerm) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !manualMode,
                        onClick = { manualMode = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        icon = { Icon(Icons.Rounded.QrCodeScanner, contentDescription = null) },
                    ) {
                        Text(tr(R.string.docklet_scan_to_pair))
                    }
                    SegmentedButton(
                        selected = manualMode,
                        onClick = { manualMode = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        icon = { Icon(Icons.Rounded.Keyboard, contentDescription = null) },
                    ) {
                        Text(tr(R.string.docklet_enter_manually))
                    }
                }
            }

            if (!manualMode && hasCameraPerm) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(24.dp)),
                ) {
                    QrScannerView(
                        canScan = !busy && !paired,
                        onDetected = { raw ->
                            if (!busy) onPairQrJson(raw)
                        },
                        onCameraError = { err -> cameraError = err },
                    )
                    ScannerOverlay(
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Black.copy(alpha = 0.6f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    ) {
                        Text(
                            text = tr(R.string.docklet_point_at_the_pairing_qr_code),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }

                if (!cameraError.isNullOrBlank()) {
                    ErrorBanner(cameraError!!)
                }

                val extras = SidekickThemeExtras.colors
                val clipboard = LocalClipboardManager.current
                val view = LocalView.current
                var copiedCmd by remember { mutableStateOf(false) }
                LaunchedEffect(copiedCmd) {
                    if (copiedCmd) {
                        delay(1500)
                        copiedCmd = false
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(tr(R.string.docklet_how_do_i_generate_a_qr), style = MaterialTheme.typography.titleSmall)
                    Text(
                        tr(R.string.docklet_run_sidekick_bridge_enroll_in_the),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = extras.codeBg,
                        border = BorderStroke(0.5.dp, extras.codeBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "sidekick-bridge enroll",
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                color = extras.codeText,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(vertical = 10.dp),
                            )
                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString("sidekick-bridge enroll"))
                                    SidekickHaptics.tick(view)
                                    copiedCmd = true
                                },
                            ) {
                                Icon(
                                    imageVector = if (copiedCmd) Icons.Rounded.Check else ActionIcons.Copy,
                                    contentDescription = tr(if (copiedCmd) R.string.docklet_copied else R.string.docklet_copy),
                                    modifier = Modifier.size(17.dp),
                                    tint = if (copiedCmd) extras.runningDot else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(tr(R.string.docklet_manual_pairing_6_digit_pairing_code), style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        value = userCode,
                        onValueChange = { userCode = it },
                        label = { Text(tr(R.string.docklet_6_digit_pairing_code_user_code)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = pskText,
                        onValueChange = { pskText = it },
                        label = { Text(tr(R.string.docklet_one_time_psk_base64)) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            val trimmed = userCode.trim()
                            if (trimmed.startsWith("{")) {
                                onPairQrJson(trimmed)
                            } else {
                                onPairManualCode(userCode, pskText)
                            }
                        },
                        enabled = !busy && (userCode.trim().startsWith("{") || (userCode.isNotBlank() && pskText.isNotBlank())),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 50.dp),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text(tr(R.string.docklet_confirm_pairing))
                        }
                    }
                    if (hasCameraPerm) {
                        OutlinedButton(
                            onClick = { manualMode = false },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(tr(R.string.docklet_switch_back_to_camera))
                        }
                    } else {
                        OutlinedButton(
                            onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(tr(R.string.docklet_grant_camera_permission_to_scan))
                        }
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                )
                                runCatching { context.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(tr(R.string.docklet_enable_camera_permission_in_system_settings))
                        }
                    }
                }
            }

            if (!status.isNullOrBlank()) {
                val msg = status
                val extras = SidekickThemeExtras.colors
                if (isError) {
                    ErrorBanner(msg)
                } else {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = extras.successContainer,
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodyMedium,
                            color = extras.onSuccessContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerOverlay(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier.graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
        },
    ) {
        drawRect(color = Color.Black.copy(alpha = 0.45f))

        val boxSize = size.minDimension * 0.64f
        val left = (size.width - boxSize) / 2f
        val top = (size.height - boxSize) / 2f
        val radius = 20.dp.toPx()

        drawRoundRect(
            color = Color.Transparent,
            topLeft = Offset(left, top),
            size = Size(boxSize, boxSize),
            cornerRadius = CornerRadius(radius, radius),
            blendMode = BlendMode.Clear,
        )

        val cornerLen = 26.dp.toPx()
        val stroke = 3.5.dp.toPx()
        val right = left + boxSize
        val bottom = top + boxSize

        drawLine(accentColor, Offset(left, top + radius), Offset(left, top + radius + cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(left + radius, top), Offset(left + radius + cornerLen, top), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(right, top + radius), Offset(right, top + radius + cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(right - radius, top), Offset(right - radius - cornerLen, top), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(left, bottom - radius), Offset(left, bottom - radius - cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(left + radius, bottom), Offset(left + radius + cornerLen, bottom), stroke, StrokeCap.Round)

        drawLine(accentColor, Offset(right, bottom - radius), Offset(right, bottom - radius - cornerLen), stroke, StrokeCap.Round)
        drawLine(accentColor, Offset(right - radius, bottom), Offset(right - radius - cornerLen, bottom), stroke, StrokeCap.Round)
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
private fun QrScannerView(
    canScan: Boolean,
    onDetected: (String) -> Unit,
    onCameraError: (String?) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val zxingReader = remember {
        MultiFormatReader().apply {
            setHints(
                mapOf(
                    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                    DecodeHintType.TRY_HARDER to true,
                ),
            )
        }
    }
    val mlkitScanner = remember {
        runCatching {
            BarcodeScanning.getClient(
                BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .build(),
            )
        }.getOrNull()
    }
    val currentCanScan by rememberUpdatedState(canScan)
    val currentOnDetected by rememberUpdatedState(onDetected)
    val currentOnCameraError by rememberUpdatedState(onCameraError)
    var lastScanMs by remember { mutableLongStateOf(0L) }
    var disposed = remember { false }
    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            disposed = true
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            executor.shutdown()
            runCatching { mlkitScanner?.close() }
        }
    }

    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                // COMPATIBLE (TextureView) avoids blank/cutout SurfaceView compositing under rounded clips & overlays.
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                if (disposed) return@addListener
                runCatching {
                    val provider = providerFuture.get()
                    if (disposed) {
                        provider.unbindAll()
                        return@runCatching
                    }
                    boundProvider = provider
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val resolutionSelector = ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                AndroidSize(1280, 960),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
                            ),
                        )
                        .build()
                    val analysis = ImageAnalysis.Builder()
                        .setResolutionSelector(resolutionSelector)
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { imageProxy ->
                        try {
                            val now = System.currentTimeMillis()
                            if (currentCanScan && now - lastScanMs > 2000L) {
                                val decoded = decodeQrFromImageProxy(imageProxy, zxingReader, mlkitScanner)
                                val ts = System.currentTimeMillis()
                                if (!decoded.isNullOrBlank() && currentCanScan && ts - lastScanMs > 2000L) {
                                    lastScanMs = ts
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        currentOnDetected(decoded)
                                    }
                                }
                            }
                        } finally {
                            imageProxy.close()
                        }
                    }
                    provider.unbindAll()
                    val camera = provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    previewView.post {
                        if (previewView.width > 0 && previewView.height > 0) {
                            val center = previewView.meteringPointFactory.createPoint(
                                previewView.width / 2f,
                                previewView.height / 2f,
                            )
                            runCatching {
                                camera.cameraControl.startFocusAndMetering(
                                    FocusMeteringAction.Builder(center).build(),
                                )
                            }
                        }
                    }
                    previewView.setOnTouchListener { v, ev ->
                        if (ev.action == MotionEvent.ACTION_UP) {
                            val pt = previewView.meteringPointFactory.createPoint(ev.x, ev.y)
                            runCatching {
                                camera.cameraControl.startFocusAndMetering(
                                    FocusMeteringAction.Builder(pt).build(),
                                )
                            }
                            v.performClick()
                        }
                        true
                    }
                    currentOnCameraError(null)
                }.onFailure { e ->
                    currentOnCameraError(tr(R.string.docklet_camera_initialization_failed, e.message ?: tr(R.string.docklet_check_camera_permission_or_device_support)))
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
    )
}

private fun decodeQrFromImageProxy(
    imageProxy: ImageProxy,
    reader: MultiFormatReader,
    mlkitScanner: BarcodeScanner?,
): String? {
    val plane = imageProxy.planes.firstOrNull() ?: return null
    val w = imageProxy.width
    val h = imageProxy.height
    if (w <= 0 || h <= 0) return null

    val buf = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    val yData = ByteArray(w * h)
    if (pixelStride == 1 && rowStride == w) {
        buf.rewind()
        buf.get(yData, 0, yData.size)
    } else {
        val rowBuf = ByteArray(rowStride)
        for (row in 0 until h) {
            buf.position(row * rowStride)
            val toRead = minOf(rowStride, buf.remaining())
            buf.get(rowBuf, 0, toRead)
            var outIdx = row * w
            var inIdx = 0
            for (col in 0 until w) {
                yData[outIdx++] = rowBuf[inIdx]
                inIdx += pixelStride
            }
        }
    }

    val fullSource = PlanarYUVLuminanceSource(yData, w, h, 0, 0, w, h, false)
    val cropW = (w * 3) / 4
    val cropH = (h * 3) / 4
    val cropLeft = (w - cropW) / 2
    val cropTop = (h - cropH) / 2
    val cropSource = PlanarYUVLuminanceSource(yData, w, h, cropLeft, cropTop, cropW, cropH, false)

    val sources = arrayOf(
        fullSource,
        fullSource.invert(),
        cropSource,
        cropSource.invert(),
    )
    for (src in sources) {
        for (bitmap in arrayOf(
            BinaryBitmap(HybridBinarizer(src)),
            BinaryBitmap(GlobalHistogramBinarizer(src)),
        )) {
            val text = runCatching { reader.decodeWithState(bitmap)?.text }.getOrNull()
            reader.reset()
            if (!text.isNullOrBlank()) return text
        }
    }

    if (mlkitScanner != null) {
        val rot = imageProxy.imageInfo.rotationDegrees
        val nv21 = ByteArray(w * h + (w * h) / 2)
        System.arraycopy(yData, 0, nv21, 0, w * h)
        java.util.Arrays.fill(nv21, w * h, nv21.size, 0x80.toByte())
        val mlText = runCatching {
            val input = InputImage.fromByteArray(nv21, w, h, rot, InputImage.IMAGE_FORMAT_NV21)
            val barcodes = Tasks.await(mlkitScanner.process(input), 250, TimeUnit.MILLISECONDS)
            barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
        }.getOrNull()
        if (!mlText.isNullOrBlank()) return mlText
    }
    return null
}
