package com.farad.xadsfly.internal.provider.yandex

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.R as CoreR
import com.farad.xadsfly.internal.inflateViews
import com.farad.xadsfly.yandex.R
import kotlin.math.roundToInt

internal fun NativeAdLayout.inflateYandexViews(container: ViewGroup): NativeAdViews {
    if (this !is NativeAdLayout.Custom) {
        if (this == NativeAdLayout.Media) {
            return inflateViews(container, builtInLayout = R.layout.xadsfly_yandex_native_media)
        }

        val views = inflateViews(container, builtInLayout = R.layout.xadsfly_yandex_native_compact)
        val row = views.root.findViewById<LinearLayout>(CoreR.id.xadsfly_native_compact_row)
        val feedbackSize = (48 * row.resources.displayMetrics.density).roundToInt()
        val feedback = ImageView(row.context).apply {
            id = R.id.xadsfly_yandex_native_feedback
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            visibility = View.GONE
        }
        row.addView(feedback, LinearLayout.LayoutParams(feedbackSize, feedbackSize))
        return views
    }

    val wrapper = LayoutInflater.from(container.context).inflate(R.layout.xadsfly_yandex_native_custom, container, false)
    val customContainer = wrapper.findViewById<ViewGroup>(R.id.xadsfly_yandex_native_custom_content)
    val views = inflateViews(customContainer)
    customContainer.addView(views.root)
    return views.copy(root = wrapper)
}
