package com.farad.xadsfly.spi

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import androidx.annotation.RestrictTo

/** Reads a non-empty string from the consuming application's manifest metadata. */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
object ManifestMetadata {
    @Suppress("DEPRECATION") // The flags overload also supports API levels 24–32.
    fun read(context: Context, key: String): String? {
        val metadata = try {
            context.packageManager.getApplicationInfo(context.packageName, PackageManager.GET_META_DATA).metaData
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val value = try {
            when (val entry = metadata?.get(key)) {
                is String -> entry
                is Int -> context.getString(entry)
                else -> return null
            }
        } catch (_: Resources.NotFoundException) {
            return null
        }
        return value.trim().takeIf { it.isNotEmpty() }
    }
}
