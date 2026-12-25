package com.mochyy.mochymusic.i18n

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes

/**
 * Texts for code that has no Compose scope (view models, enums, notifications). They read the
 * application resources, which already follow the language picked in the app.
 */
internal object AppTextHolder {
    @Volatile
    var context: Context? = null
}

fun appText(@StringRes id: Int, vararg args: Any?): String {
    val res = AppTextHolder.context?.resources ?: return ""
    return runCatching {
        if (args.isEmpty()) res.getString(id) else res.getString(id, *args)
    }.getOrDefault("")
}

fun appPlural(@PluralsRes id: Int, count: Int, vararg args: Any?): String {
    val res = AppTextHolder.context?.resources ?: return ""
    return runCatching {
        res.getQuantityString(id, count, *(if (args.isEmpty()) arrayOf<Any?>(count) else args))
    }.getOrDefault("")
}
