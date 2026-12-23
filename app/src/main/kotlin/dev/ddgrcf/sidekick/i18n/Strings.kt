package dev.ddgrcf.sidekick.i18n

import android.content.res.Resources
import androidx.annotation.StringRes

// Keep the application resources, which Android updates when the app locale changes.
@Volatile private lateinit var strings: Resources

internal fun initializeStrings(resources: Resources) {
    strings = resources
}

internal fun tr(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) strings.getString(id) else strings.getString(id, *args)

internal fun quantity(@androidx.annotation.PluralsRes id: Int, count: Number, vararg args: Any?): String =
    strings.getQuantityString(id, count.toInt(), count, *args)
