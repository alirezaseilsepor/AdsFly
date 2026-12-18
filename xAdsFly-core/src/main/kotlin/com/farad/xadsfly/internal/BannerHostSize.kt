package com.farad.xadsfly.internal

import android.view.ViewGroup
import androidx.annotation.RestrictTo
import kotlin.math.roundToInt

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
class BannerHostSize(host: ViewGroup) {
    private val density = host.resources.displayMetrics.density
    private val widthPx = host.width - host.paddingLeft - host.paddingRight
    private val heightPx = host.layoutParams?.height
        ?.takeUnless { it == ViewGroup.LayoutParams.WRAP_CONTENT }
        ?.let { host.height - host.paddingTop - host.paddingBottom }

    val widthDp = (widthPx / density).toInt()

    fun fits(widthDp: Int, heightDp: Int): Boolean =
        widthDp > 0 && heightDp > 0 && toPixels(widthDp) <= widthPx &&
            (heightPx == null || toPixels(heightDp) <= heightPx)

    fun toPixels(dp: Int): Int = (dp * density).roundToInt()
}
