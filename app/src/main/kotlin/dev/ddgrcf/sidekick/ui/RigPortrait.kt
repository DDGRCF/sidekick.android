package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import dev.ddgrcf.sidekick.R
import dev.ddgrcf.sidekick.motion.BotMotion
import dev.ddgrcf.sidekick.motion.MotionFrame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

// 只缓存裁好的头像。图集解码在后台串行进行，避免列表中每一行持有完整图集。
private object Portraits {
    private val tiles = LruCache<Int, ImageBitmap>(27)
    fun image(pose: Int, slot: Int) = tiles[pose * 9 + slot]
    @Synchronized fun load(context: Context, pose: Int, slot: Int): ImageBitmap? {
        image(pose, slot)?.let { return it }
        val id = when (pose) { 1 -> R.raw.rig_smile; 2 -> R.raw.rig_work; else -> R.raw.rig_idle }
        val sheet = BitmapFactory.decodeResource(context.resources, id,
            BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2 }) ?: return null
        val w = sheet.width / 3
        val h = sheet.height / 3
        if (w > 6 && h > 6) repeat(9) { i ->
            val tile = Bitmap.createBitmap(sheet, i % 3 * w + 2, i / 3 * h + 2, w - 4, h - 4)
            tiles.put(pose * 9 + i, tile.asImageBitmap())
        }
        return image(pose, slot)
    }
}

private val pixelTiles by lazy {
    BotMotion.sprites.mapValues { (_, tile) ->
        Bitmap.createBitmap(tile.argb, tile.width, tile.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}

@Composable
private fun PixelBot(frame: MotionFrame) {
    Canvas(Modifier.fillMaxSize().background(Color(0xffccece7))) {
        val unit = size.width / 32
        for (layer in frame.layers()) {
            val tile = pixelTiles.getValue(layer.sprite)
            drawImage(tile, dstOffset = IntOffset((layer.x * unit).roundToInt(), (layer.y * unit).roundToInt()),
                dstSize = IntSize((tile.width * unit).roundToInt(), (tile.height * unit).roundToInt()),
                filterQuality = FilterQuality.None)
        }
    }
}

@Composable
internal fun RigPortrait(person: RigIdentity, size: Dp, phase: String = "still", modifier: Modifier = Modifier) {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val reduced = lifecycle != Lifecycle.State.RESUMED || !ValueAnimator.areAnimatorsEnabled()
    val bunny = person.portrait == RIVE_BUNNY
    val frozen = reduced || bunny
    var frame by remember(phase, frozen) { mutableStateOf(BotMotion.sample(phase, 0, frozen)) }
    LaunchedEffect(phase, frozen) {
        val start = SystemClock.uptimeMillis()
        while (!frame.finished) {
            delay(if (phase == "idle") 110L else 60L)
            frame = BotMotion.sample(phase, SystemClock.uptimeMillis() - start, reduced)
        }
    }
    Box(modifier.size(size)) {
        Box(
            Modifier.fillMaxSize()
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f), CircleShape),
        ) {
            if (bunny) {
                RiveBunny(when {
                    reduced -> "still"
                    phase == "blink" -> "blink"
                    else -> BotMotion.action(phase)
                })
            } else if (person.portrait == 9) {
                Box(Modifier.fillMaxSize().background(Color(0xffccece7)).graphicsLayer {
                    translationX = this.size.width * frame.x / 100
                    translationY = this.size.height * frame.y / 100
                    rotationZ = frame.angle
                }) { PixelBot(frame) }
            } else {
                val context = LocalContext.current.applicationContext
                val slot = person.portrait
                val pose = frame.pose
                var picture by remember(slot) { mutableStateOf(Portraits.image(pose, slot) ?: Portraits.image(0, slot)) }
                LaunchedEffect(pose, slot) {
                    picture = Portraits.image(pose, slot) ?: withContext(Dispatchers.Default) { Portraits.load(context, pose, slot) }
                }
                picture?.let {
                    Image(it, null, Modifier.fillMaxSize().graphicsLayer {
                        rotationZ = frame.angle
                        translationX = this.size.width * frame.x / 100
                        translationY = this.size.height * frame.y / 100
                        scaleX = 1.11f
                        scaleY = 1.11f
                    })
                }
            }
        }
        frame.badge?.let { badge ->
            Image(pixelTiles.getValue(badge), null,
                Modifier.align(Alignment.BottomEnd).size(size * .37f).graphicsLayer {
                    translationY = this.size.height * frame.y / 40
                }.background(MaterialTheme.colorScheme.surface, CircleShape).padding(1.dp),
                filterQuality = FilterQuality.None)
        }
    }
}
