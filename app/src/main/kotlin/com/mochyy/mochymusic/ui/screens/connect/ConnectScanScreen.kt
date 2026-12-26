// ConnectScanScreen.kt: an in-app QR reader (CameraX + zxing, no Google services). It hands the code it read back to whoever opened it.

package com.mochyy.mochymusic.ui.screens.connect

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.screens.listentogether.DezzyGirl
import com.mochyy.mochymusic.ui.screens.listentogether.ltBottomInset
import com.mochyy.mochymusic.ui.screens.listentogether.ltTopInset
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Reads a Dezzy link QR. [title] is what the top says (the kind of device being linked).
 * The code goes back through the previous screen's saved state (key [ConnectRoutes.ScannedKey]),
 * or `typeKey` is set when the person would rather write it.
 */
@Composable
fun ConnectScanScreen(
    navController: NavController,
    title: String,
    /** turns the text of a scanned QR into what is handed back, or null when the QR is not the one wanted (Connect's own check by default) */
    accept: (String) -> String? = {
        when (val verdict = ConnectQr.classify(it)) {
            is QrVerdict.Code -> verdict.code
            // a shared card's code: handed to the app's own link opener instead of the previous screen
            is QrVerdict.Item -> ItemMark + verdict.link
            else -> null
        }
    },
    /** the saved-state key the result is left under on the previous screen */
    resultKey: String = ConnectRoutes.ScannedKey,
    /** replaces the heading and the line under it (the social network scans people, not computers) */
    prompt: String? = null,
    hint: String? = null,
) {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var hasCamera by remember { mutableStateOf(cameraGranted(context)) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hasCamera = ok
        denied = !ok
    }
    // the camera is asked for here, when somebody chose to scan, and never before
    LaunchedEffect(Unit) {
        if (!hasCamera && !asked) {
            asked = true
            launcher.launch(Manifest.permission.CAMERA)
        }
    }
    // coming back from the settings page with the camera allowed
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && cameraGranted(context)) {
                hasCamera = true
                denied = false
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    val handle = navController.previousBackStackEntry?.savedStateHandle
    val write = {
        handle?.set(ConnectRoutes.TypeKey, true)
        navController.navigateUp()
        Unit
    }
    // over the camera everything stays white on dark
    androidx.compose.runtime.CompositionLocalProvider(LocalConnectAlwaysDark provides true) { if (hasCamera) {
        ScannerView(
            title = title,
            accept = accept,
            prompt = prompt,
            hint = hint,
            onCode = { code ->
                if (code.startsWith(ItemMark)) {
                    // back to where the scan began, then the card's link goes where any shared link goes
                    navController.navigateUp()
                    com.mochyy.mochymusic.ui.player.share.item.ItemShareOpen.handle(context, navController, scope, code.removePrefix(ItemMark))
                } else {
                    handle?.set(resultKey, code)
                    navController.navigateUp()
                }
            },
            onBack = { navController.navigateUp() },
            onWrite = write,
        )
    } else if (denied) {
        NoCamera(
            onBack = { navController.navigateUp() },
            onWrite = write,
            onSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(intent) }
            },
        )
    }
    }
}

// marks a scan result as a shared card's link, so it can't be mistaken for a link code
private const val ItemMark = "\u0000item:"

private fun cameraGranted(context: Context) =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

@Composable
private fun ScannerView(
    title: String,
    accept: (String) -> String?,
    prompt: String?,
    hint: String?,
    onCode: (String) -> Unit,
    onBack: () -> Unit,
    onWrite: () -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = LocalView.current
    val foreign = remember { mutableStateOf(false) }
    val onCodeNow by rememberUpdatedState(onCode)
    val laser by rememberPhase(1_800, reverse = true)
    val finished = remember { AtomicBoolean(false) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val previewView = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    // the camera is on only while this screen is, and let go as soon as it leaves
    DisposableEffect(owner) {
        // a camera that fails to start must never close the app: the "type it by hand" button stays
        val future = runCatching { ProcessCameraProvider.getInstance(context) }.getOrNull()
        var provider: ProcessCameraProvider? = null
        future?.addListener({ try {
            val p = runCatching { future.get() }.getOrNull() ?: return@addListener
            provider = p
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { image ->
                try {
                    if (finished.get()) return@setAnalyzer
                    // only the brightness plane is needed to find a QR
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                    val text = ConnectQr.decode(bytes, plane.rowStride, image.width, image.height, image.imageInfo.rotationDegrees)
                    if (text != null) {
                        val accepted = accept(text)
                        if (accepted != null) {
                            if (finished.compareAndSet(false, true)) {
                                ContextCompat.getMainExecutor(context).execute {
                                    view.performHapticFeedback(
                                        if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS,
                                    )
                                    onCodeNow(accepted)
                                }
                            }
                        } else {
                            ContextCompat.getMainExecutor(context).execute { foreign.value = true }
                        }
                    }
                } catch (e: Throwable) {
                    // one bad frame is skipped, the next one is read
                    Timber.w(e, "QR frame skipped")
                } finally {
                    image.close()
                }
            }
            runCatching {
                p.unbindAll()
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            }
        } catch (e: Throwable) {
            Timber.e(e, "QR camera failed to start")
        } }, ContextCompat.getMainExecutor(context))
        onDispose {
            finished.set(true)
            runCatching { provider?.unbindAll() }
            executor.shutdown()
        }
    }
    // the "not Dezzy's" note goes away by itself and the reader keeps looking
    LaunchedEffect(foreign.value) {
        if (foreign.value) {
            delay(2_500)
            foreign.value = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.55f), 0.3f to Color.Transparent, 1f to Color.Transparent)))
        // the frame keeps the space above the text for itself: they are stacked, so they can never sit on each other
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(
                Modifier.weight(1f).fillMaxWidth().padding(top = ltTopInset() + 64.dp, bottom = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                val box = minOf(maxWidth * 0.68f, maxHeight * 0.9f, 260.dp)
                Box(
                    Modifier
                        .size(box)
                        .drawBehind {
                            val l = 28.dp.toPx()
                            val s = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                            val w = size.width
                            val h = size.height
                            val c = Color.White
                            listOf(
                                Triple(Offset(0f, l), Offset(0f, 0f), Offset(l, 0f)),
                                Triple(Offset(w - l, 0f), Offset(w, 0f), Offset(w, l)),
                                Triple(Offset(w, h - l), Offset(w, h), Offset(w - l, h)),
                                Triple(Offset(l, h), Offset(0f, h), Offset(0f, h - l)),
                            ).forEach { (a, b, d) ->
                                drawLine(c, a, b, s.width, StrokeCap.Round)
                                drawLine(c, b, d, s.width, StrokeCap.Round)
                            }
                            val y = h * (0.1f + 0.8f * laser)
                            drawLine(Color(0xFFFFC2A3), Offset(12.dp.toPx(), y), Offset(w - 12.dp.toPx(), y), 3.dp.toPx(), StrokeCap.Round)
                        },
                )
            }
            // a solid panel: the words never have the camera's picture moving behind them
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp))
                    .background(Color(0xFF121214))
                    .padding(start = 24.dp, end = 24.dp, top = 26.dp, bottom = ltBottomInset() + 22.dp),
            ) {
                ConnectTitle(
                    if (foreign.value) stringResource(R.string.connect_scan_foreign) else prompt ?: stringResource(R.string.connect_scan_title),
                    // the line stays while the title changes, so the frame does not jump
                    if (prompt != null) hint else stringResource(R.string.connect_scan_body),
                    size = 26,
                )
                Spacer(Modifier.height(22.dp))
                ConnectButton(stringResource(R.string.connect_write_code), onWrite, Modifier.fillMaxWidth())
            }
        }
        ConnectTopBar(
            start = { ConnectBack(onBack) },
            center = { ConnectText(title, size = 16.sp, weight = FontWeight.SemiBold) },
        )
    }
}

/** the camera is not allowed (or there is none): the way to allow it, and always the way to write the code */
@Composable
private fun NoCamera(onBack: () -> Unit, onWrite: () -> Unit, onSettings: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val w = maxWidth
            val h = maxHeight
            Image(
                painter = painterResource(R.drawable.dezzy_graffiti),
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                alpha = 0.35f,
                modifier = Modifier.requiredWidth(w * 430f / 390f).offset(x = -(w * 20f / 390f), y = 52.dp),
            )
            DezzyGirl(Modifier.requiredWidth(w * 450f / 390f).offset(x = -(w * 30f / 390f), y = 20.dp))
            Box(
                Modifier.offset(y = h * 0.35f).fillMaxWidth().height(h * 0.3f)
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.8f to Color.Black, 1f to Color.Black)),
            )
            Box(Modifier.offset(y = h * 0.65f).fillMaxSize().background(Color.Black))
        }
        ConnectTopBar(start = { ConnectBack(onBack) })
        Column(
            Modifier.align(Alignment.BottomStart).padding(horizontal = 16.dp).padding(bottom = ltBottomInset() + 22.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ConnectTitle(stringResource(R.string.connect_nocam_title), stringResource(R.string.connect_nocam_body), Modifier.padding(bottom = 10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConnectButton(stringResource(R.string.connect_write_code_short), onWrite, Modifier.weight(1f))
                ConnectButton(stringResource(R.string.connect_open_app_settings), onSettings, Modifier.weight(1f), filled = true)
            }
        }
    }
}
