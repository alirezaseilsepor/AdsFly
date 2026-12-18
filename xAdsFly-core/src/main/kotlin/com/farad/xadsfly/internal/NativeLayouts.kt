package com.farad.xadsfly.internal

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.LayoutRes
import androidx.annotation.RestrictTo
import com.farad.xadsfly.NativeAdLayout
import com.farad.xadsfly.NativeAdViews
import com.farad.xadsfly.R
import kotlin.math.roundToInt

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun NativeAdLayout.inflateViews(
    container: ViewGroup,
    @LayoutRes builtInLayout: Int = if (this == NativeAdLayout.Compact) {
        R.layout.xadsfly_native_compact
    } else {
        R.layout.xadsfly_native_ad
    },
): NativeAdViews {
    val inflater = LayoutInflater.from(container.context)
    val views = if (this is NativeAdLayout.Custom) {
        createViews(inflater, container)
    } else {
        val root = inflater.inflate(builtInLayout, container, false)
        val media = root.findViewById<ViewGroup>(R.id.xadsfly_native_media)
        if (this == NativeAdLayout.Media) {
            media.layoutParams = media.layoutParams.apply {
                height = (180 * media.resources.displayMetrics.density).roundToInt()
            }
        }
        NativeAdViews(
            root = root,
            title = root.findViewById(R.id.xadsfly_native_title),
            sponsored = root.findViewById(R.id.xadsfly_native_sponsored),
            body = root.findViewById(R.id.xadsfly_native_body),
            icon = root.findViewById(R.id.xadsfly_native_icon),
            mediaContainer = media,
            callToAction = root.findViewById(R.id.xadsfly_native_cta),
        )
    }

    require(views.root !== container && views.root.parent == null) { "The native ad root must be unattached." }
    val assets = listOfNotNull(views.title, views.sponsored, views.body, views.icon, views.mediaContainer, views.callToAction)
    require(assets.distinct().size == assets.size && assets.all { it.isWithin(views.root) }) {
        "Native ad assets must be distinct views inside the layout root."
    }
    require(views.title.isVisibleWithin(views.root) && views.sponsored.isVisibleWithin(views.root)) {
        "The native ad title and attribution must be visible."
    }
    if (views.sponsored.text.isNullOrBlank()) views.sponsored.text = attribution(views.sponsored)
    return views
}

@get:RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
val NativeAdViews.inlineMediaContainer: ViewGroup?
    get() = root.findViewById(R.id.xadsfly_native_inline_media)

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun NativeAdViews.useInlineMedia(prepare: (ViewGroup) -> Boolean = { true }): ViewGroup? {
    val inlineMedia = inlineMediaContainer ?: return null
    if (!prepare(inlineMedia)) return null

    mediaContainer?.visibility = View.GONE
    inlineMedia.visibility = View.VISIBLE
    return inlineMedia
}

private fun attribution(view: View): String =
    if (view.resources.configuration.locales[0]?.language == "fa") "تبلیغ" else "Ad"

private fun View.isWithin(root: View, requireVisible: Boolean = false): Boolean {
    var child: View? = this
    while (child != null) {
        if (requireVisible && (child.visibility != View.VISIBLE || child.alpha <= 0f)) return false
        if (child === root) return true
        child = child.parent as? View
    }
    return false
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
fun View.isVisibleWithin(root: View): Boolean = isWithin(root, requireVisible = true)
