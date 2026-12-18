package com.kite.mnewapi.ui.motion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kite.mnewapi.R
import com.kite.mnewapi.ui.component.InkLogoSize
import com.kite.mnewapi.ui.theme.Paper
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PaperLoadScope<T>(private val onProgress: (Float) -> Unit) {
    private var redirected: T? = null

    fun report(value: Float) {
        onProgress(value)
    }

    fun redirect(page: T) {
        redirected = page
    }

    internal fun destination(fallback: T): T = redirected ?: fallback
}

interface PaperNavigation<T> {
    fun go(
        page: T,
        load: (suspend PaperLoadScope<T>.() -> Unit)? = null,
        record: Boolean = true,
        clearHistoryOnArrival: Boolean = false,
    )

    fun back(): Boolean
}

private enum class PaperPhase {
    Settled,
    Shrinking,
    Loading,
    Expanding,
}

private class PageShot(
    val id: Int,
    val bitmap: Bitmap?,
)

@Stable
class PaperTransitionState<T>(
    initial: T,
    private val scope: CoroutineScope,
) : PaperNavigation<T> {
    var page by mutableStateOf(initial)
        private set
    var showProgress by mutableStateOf(false)
        private set
    var determinate by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var sheet by mutableStateOf<Bitmap?>(null)
        private set
    var cover by mutableStateOf(false)
        private set
    var revealing by mutableStateOf(false)
        private set

    val warp = Animatable(0f)

    private val history = ArrayDeque<T>()
    private var phase by mutableStateOf(PaperPhase.Settled)
    private var motion: Job? = null
    private var captureId = 0
    private val captureRequest = Channel<Int>(Channel.UNLIMITED)
    private val captureResult = Channel<PageShot>(Channel.UNLIMITED)

    val moving: Boolean
        get() = phase != PaperPhase.Settled

    internal suspend fun awaitCaptureRequest(): Int = captureRequest.receive()

    internal suspend fun deliverCapture(id: Int, bitmap: Bitmap?) {
        captureResult.send(PageShot(id, bitmap))
    }

    override fun go(
        page: T,
        load: (suspend PaperLoadScope<T>.() -> Unit)?,
        record: Boolean,
        clearHistoryOnArrival: Boolean,
    ) {
        if (page == this.page && load == null && phase == PaperPhase.Settled) return
        start(page, load, record, clearHistoryOnArrival)
    }

    override fun back(): Boolean {
        if (phase == PaperPhase.Shrinking || phase == PaperPhase.Loading) {
            motion?.cancel()
            motion = scope.launch {
                showProgress = false
                revealing = false
                phase = PaperPhase.Shrinking
                warp.animateTo(0f, tween(ShrinkMillis, easing = PaperShrink))
                cover = false
                sheet = null
                phase = PaperPhase.Settled
            }
            return true
        }
        val previous = history.removeLastOrNull() ?: return false
        start(previous, load = null, record = false, clearHistoryOnArrival = false)
        return true
    }

    private fun start(
        target: T,
        load: (suspend PaperLoadScope<T>.() -> Unit)?,
        record: Boolean,
        clearHistoryOnArrival: Boolean,
    ) {
        motion?.cancel()
        val job = scope.launch {
            val origin = page
            val shouldRecord = record && phase == PaperPhase.Settled
            phase = PaperPhase.Shrinking
            showProgress = false
            val outgoing = requestSheet()
            if (outgoing != null) {
                sheet = outgoing
                cover = true
            }
            warp.animateTo(1f, tween(ShrinkMillis, easing = PaperShrink))
            val destination = if (load != null) {
                phase = PaperPhase.Loading
                determinate = false
                progress = 0f
                showProgress = true
                val loadScope = PaperLoadScope<T> { value ->
                    determinate = true
                    progress = value.coerceIn(0f, 1f)
                }
                loadScope.load()
                showProgress = false
                loadScope.destination(target)
            } else {
                delay(SettleMillis)
                target
            }
            if (clearHistoryOnArrival && destination == target) {
                history.clear()
            } else if (shouldRecord && destination != origin) {
                history.addLast(origin)
            }
            page = destination
            val incoming = requestSheet()
            if (incoming != null) {
                sheet = incoming
                cover = true
            }
            revealing = true
            phase = PaperPhase.Expanding
            warp.animateTo(0f, tween(ExpandMillis, easing = PaperExpand))
            cover = false
            revealing = false
            sheet = null
            phase = PaperPhase.Settled
        }
        motion = job
        job.invokeOnCompletion { cause ->
            if (cause != null && motion === job) {
                showProgress = false
            }
        }
    }

    private suspend fun requestSheet(): Bitmap? {
        val id = ++captureId
        captureRequest.send(id)
        while (true) {
            val shot = captureResult.receive()
            if (shot.id == id) return shot.bitmap
            shot.bitmap?.recycle()
        }
    }

    private companion object {
        const val ShrinkMillis = 280
        const val SettleMillis = 40L
        const val ExpandMillis = 360
        val PaperShrink = LinearEasing
        val PaperExpand = CubicBezierEasing(0.2f, 0.15f, 0.2f, 1f)
    }
}

@Composable
fun <T> rememberPaperTransition(initial: T): PaperTransitionState<T> {
    val scope = rememberCoroutineScope()
    return remember(scope) { PaperTransitionState(initial, scope) }
}

@Composable
fun <T> PaperTransition(
    state: PaperTransitionState<T>,
    modifier: Modifier = Modifier,
    page: @Composable (T) -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val logoPx = with(density) { InkLogoSize.toPx() }
    val logoFrame = remember(context) { loadLogoFrame(context) }
    val layer = rememberGraphicsLayer()
    val warp = state.warp.value
    val bitmap = state.sheet
    if (bitmap != null) {
        DisposableEffect(bitmap) {
            onDispose {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
    }
    LaunchedEffect(state, layer) {
        while (true) {
            val id = state.awaitCaptureRequest()
            withFrameNanos { }
            withFrameNanos { }
            val shot = try {
                val image = layer.toImageBitmap()
                val raw = image.asAndroidBitmap()
                raw.copy(Bitmap.Config.ARGB_8888, false)
            } catch (error: CancellationException) {
                throw error
            } catch (error: RuntimeException) {
                Log.e(TAG, "page capture failed", error)
                null
            }
            state.deliverCapture(id, shot)
        }
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Paper),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    if (size.width > 1f && size.height > 1f) {
                        layer.record(IntSize(size.width.toInt(), size.height.toInt())) {
                            this@drawWithContent.drawContent()
                        }
                        drawLayer(layer)
                    } else {
                        drawContent()
                    }
                },
        ) {
            page(state.page)
        }
        if (state.cover && warp > 0f) {
            val curtain = if (state.revealing) warp else 1f
            val closed = if (state.revealing) 1f else warp
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = curtain },
            ) {
                val boxLeft = (size.width - logoPx) / 2f
                val boxTop = (size.height - logoPx) / 2f
                val holeLeft = lerp(0f, boxLeft + logoFrame.left * logoPx, closed)
                val holeTop = lerp(0f, boxTop + logoFrame.top * logoPx, closed)
                val holeRight = lerp(size.width, boxLeft + logoFrame.right * logoPx, closed)
                val holeBottom = lerp(size.height, boxTop + logoFrame.bottom * logoPx, closed)
                drawRect(Color.Black, androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Size(size.width, holeTop))
                drawRect(
                    Color.Black,
                    androidx.compose.ui.geometry.Offset(0f, holeBottom),
                    androidx.compose.ui.geometry.Size(size.width, (size.height - holeBottom).coerceAtLeast(0f)),
                )
                drawRect(
                    Color.Black,
                    androidx.compose.ui.geometry.Offset(0f, holeTop),
                    androidx.compose.ui.geometry.Size(holeLeft, (holeBottom - holeTop).coerceAtLeast(0f)),
                )
                drawRect(
                    Color.Black,
                    androidx.compose.ui.geometry.Offset(holeRight, holeTop),
                    androidx.compose.ui.geometry.Size((size.width - holeRight).coerceAtLeast(0f), (holeBottom - holeTop).coerceAtLeast(0f)),
                )
                val seal = if (state.revealing) 1f else ((closed - 0.96f) / 0.04f).coerceIn(0f, 1f)
                if (seal > 0f) {
                    drawRect(
                        Color.Black.copy(alpha = seal),
                        androidx.compose.ui.geometry.Offset(holeLeft, holeTop),
                        androidx.compose.ui.geometry.Size(
                            (holeRight - holeLeft).coerceAtLeast(0f),
                            (holeBottom - holeTop).coerceAtLeast(0f),
                        ),
                    )
                }
            }
            val logoAlpha = if (state.revealing) {
                warp
            } else {
                ((warp - 0.96f) / 0.04f).coerceIn(0f, 1f)
            }
            if (logoAlpha > 0f) {
                Image(
                    painter = painterResource(R.drawable.ink_logo),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(InkLogoSize)
                        .graphicsLayer { alpha = logoAlpha },
                )
            }
        }
        if (state.moving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                event.changes.forEach { it.consume() }
                            }
                        }
                    },
            )
        }
        if (state.showProgress) {
            val bar = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 32.dp, end = 32.dp, bottom = 28.dp)
                .fillMaxWidth()
            if (state.determinate) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = bar,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            } else {
                LinearProgressIndicator(
                    modifier = bar,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                )
            }
        }
    }
}

private const val TAG = "PaperWarp"

private class LogoFrame(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

private fun loadLogoFrame(context: android.content.Context): LogoFrame {
    val bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.ink_logo)
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    var minX = width
    var minY = height
    var maxX = 0
    var maxY = 0
    for (y in 0 until height) {
        for (x in 0 until width) {
            val alpha = pixels[y * width + x] ushr 24
            if (alpha > 16) {
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
    }
    bitmap.recycle()
    if (maxX < minX || maxY < minY) return LogoFrame(0f, 0f, 1f, 1f)
    return LogoFrame(
        left = minX / width.toFloat(),
        top = minY / height.toFloat(),
        right = (maxX + 1) / width.toFloat(),
        bottom = (maxY + 1) / height.toFloat(),
    )
}

private fun lerp(start: Float, end: Float, amount: Float): Float = start + (end - start) * amount

