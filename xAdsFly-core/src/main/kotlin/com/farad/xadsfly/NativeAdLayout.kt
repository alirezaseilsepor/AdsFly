package com.farad.xadsfly

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.RestrictTo

sealed interface NativeAdLayout {
    /** A compact row for non-video ads. Configure a non-video zone for Tapsell. */
    data object Compact : NativeAdLayout

    /** A larger native layout that supports images and video. */
    data object Media : NativeAdLayout

    /** Uses [defaultLayout] for networks without an entry in [overrides]. */
    class ByNetwork(
        val defaultLayout: NativeAdLayout,
        overrides: Map<AdNetwork, NativeAdLayout>,
    ) : NativeAdLayout {
        internal val overrides = overrides.toMap()
    }

    /**
     * Creates a fresh layout root without attaching it to the supplied parent. Keep the title
     * and attribution visible.
     *
     * For AdMob, reserve the top-end corner for AdChoices. Provide a call to action, an icon
     * when supplied, and an empty media container at least 120 by 120 dp for video.
     *
     * For Yandex, provide an empty, visible media container for image or video assets. It
     * must be at least 300 by 160 dp for video. App install creatives that supply an icon
     * need a visible icon view. The SDK supplies Yandex's additional disclosure views.
     *
     * For Tapsell, use an Android [Button][android.widget.Button] if you provide a call to action.
     * If you provide a media container, keep it empty and visible for the SDK's media view.
     */
    class Custom(
        val createViews: (inflater: LayoutInflater, parent: ViewGroup) -> NativeAdViews,
    ) : NativeAdLayout
}

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
tailrec fun NativeAdLayout.forNetwork(network: AdNetwork): NativeAdLayout =
    if (this is NativeAdLayout.ByNetwork) {
        (overrides[network] ?: defaultLayout).forNetwork(network)
    } else {
        this
    }

/** Asset views inside [root]. Keep [sponsored] visible as the ad's attribution. */
data class NativeAdViews(
    val root: View,
    val title: TextView,
    val sponsored: TextView,
    val body: TextView? = null,
    val icon: ImageView? = null,
    val mediaContainer: ViewGroup? = null,
    val callToAction: TextView? = null,
)
