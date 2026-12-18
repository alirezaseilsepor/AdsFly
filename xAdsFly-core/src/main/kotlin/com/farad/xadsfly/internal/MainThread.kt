package com.farad.xadsfly.internal

import android.os.Handler
import android.os.Looper
import androidx.annotation.RestrictTo

@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
val mainHandler = Handler(Looper.getMainLooper())
