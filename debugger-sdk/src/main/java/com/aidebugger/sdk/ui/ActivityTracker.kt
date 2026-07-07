package com.aidebugger.sdk.ui

import android.app.Activity
import java.lang.ref.WeakReference

internal object ActivityTracker {
    @Volatile
    var current: WeakReference<Activity>? = null
}
