package com.farad.xadsfly

import android.app.Activity

/** Owns a single ad request and the resources it acquires. */
interface AdHandle {
    val isDestroyed: Boolean

    /** Cancels pending work and releases owned resources. Safe to call more than once. */
    fun destroy()
}

interface InterstitialAdHandle : AdHandle {
    /** Shows the loaded interstitial once within 30 minutes. Dismissal or show failure releases it. */
    fun show(activity: Activity, listener: FullScreenAdListener)
}

interface RewardedAdHandle : AdHandle {
    /** Shows the loaded rewarded ad once within 30 minutes. Dismissal or show failure releases it. */
    fun show(activity: Activity, listener: RewardedAdListener)
}
