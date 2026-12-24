package dev.ddgrcf.sidekick.ui

import android.animation.ValueAnimator
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.imageResource
import app.rive.*
import app.rive.Result.Success
import app.rive.runtime.kotlin.core.Rive as RiveRuntime
import dev.ddgrcf.sidekick.R

internal const val RIVE_BUNNY = 10

private object BunnyRuntime {
    private var ready: Boolean? = null

    @Synchronized fun initialize(context: Context): Boolean {
        ready?.let { return it }
        return try {
            RiveRuntime.init(context.applicationContext)
            true
        } catch (_: LinkageError) {
            false
        } catch (_: RuntimeException) {
            false
        }.also { ready = it }
    }
}

private val LocalBunnyFile = compositionLocalOf<RiveFile?> { null }

// 同一个工作区共享文件和渲染线程，画板与状态机由每个动态头像独立持有。
@Composable
private fun rememberBunnyFile(): RiveFile? {
    val context = LocalContext.current
    if (LocalInspectionMode.current || !LocalView.current.isHardwareAccelerated ||
        !ValueAnimator.areAnimatorsEnabled() ||
        !remember { BunnyRuntime.initialize(context) }) return null
    val worker = rememberRiveWorkerOrNull() ?: return null
    val source = RiveFileSource.RawRes(R.raw.rig_bunny, context.resources)
    return (rememberRiveFile(source, worker) as? Success)?.value
}

@Composable
internal fun RigRiveProvider(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBunnyFile provides rememberBunnyFile(), content = content)
}

@Composable
internal fun RiveBunny(action: String) {
    Image(ImageBitmap.imageResource(R.drawable.rig_bunny_still), null, Modifier.fillMaxSize())
    if (action == "still") return
    val file = LocalBunnyFile.current ?: return
    key(action) { BunnyAnimation(file, action) }
}

@Composable
private fun BunnyAnimation(file: RiveFile, action: String) {
    val board = (rememberArtboardResult(file) as? Success)?.value ?: return
    val machine = (rememberStateMachineResult(board, action) as? Success)?.value ?: return
    Rive(file, Modifier.fillMaxSize(), artboard = board, stateMachine = machine,
        frameRate = RiveFrameRate.Capped(30f), pointerInputMode = RivePointerInputMode.PassThrough)
}
