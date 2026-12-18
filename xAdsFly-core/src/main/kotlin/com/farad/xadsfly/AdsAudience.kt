package com.farad.xadsfly

/** The app's audience policy, applied before initializing an ad SDK or requesting ads. */
enum class AdsAudience {
    /** Child-directed experiences, typically for users under 13. */
    CHILD,

    /** Teen-directed experiences, typically for users aged 13 to 17. */
    TEEN,

    /** General-audience experiences, including adult audiences (18+). */
    GENERAL,
}
