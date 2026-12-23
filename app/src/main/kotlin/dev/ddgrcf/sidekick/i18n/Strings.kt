package dev.ddgrcf.sidekick.i18n

import android.content.res.Resources
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

// Android 会原地更新同一个 Resources。额外保存语言列表，让读取 tr 和 quantity 的
// Compose 节点能在语言变化时刷新，并保留当前页面和滚动状态。
private data class Catalog(val resources: Resources, val locales: LocaleList)
private var catalog by mutableStateOf<Catalog?>(null)
private val strings: Resources get() = checkNotNull(catalog).resources

internal fun initializeStrings(resources: Resources) {
    catalog = Catalog(resources, resources.configuration.locales)
}

internal fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) strings.getString(id) else strings.getString(id, *args)

internal fun quantity(@androidx.annotation.PluralsRes id: Int, count: Number, vararg args: Any?): String =
    strings.getQuantityString(id, count.toInt(), count, *args)
