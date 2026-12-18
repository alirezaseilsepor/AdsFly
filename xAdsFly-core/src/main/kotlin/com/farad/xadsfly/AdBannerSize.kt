package com.farad.xadsfly

sealed interface AdBannerSize {
    /** Uses the measured width of the host and respects any fixed height. */
    data object Adaptive : AdBannerSize

    enum class Fixed(val widthDp: Int, val heightDp: Int) : AdBannerSize {
        STANDARD(320, 50),
        LARGE(320, 100),
        MEDIUM_RECTANGLE(300, 250),
        FULL_BANNER(468, 60),
        LEADERBOARD(728, 90),
    }
}
