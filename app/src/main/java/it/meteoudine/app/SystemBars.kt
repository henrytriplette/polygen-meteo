package it.meteoudine.app

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * Android 15+ draws apps under the status and navigation bars; add their height to this
 * view's own padding so the content starts below the clock and above the gesture bar.
 */
fun View.padForSystemBars() {
    val left = paddingLeft; val top = paddingTop; val right = paddingRight; val bottom = paddingBottom
    setOnApplyWindowInsetsListener { v, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(left + bars.left, top + bars.top, right + bars.right, bottom + bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            v.setPadding(left + insets.systemWindowInsetLeft, top + insets.systemWindowInsetTop, right + insets.systemWindowInsetRight, bottom + insets.systemWindowInsetBottom)
        }
        insets
    }
}

/** Dark status/navigation icons on the light theme, light icons on the dark one. */
fun Activity.styleSystemBars(dark: Boolean) {
    if (Build.VERSION.SDK_INT >= 30) {
        val flags = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        // decorView creates the window's views if setContentView has not run yet;
        // window.insetsController alone is null at that point.
        window.decorView.windowInsetsController?.setSystemBarsAppearance(if (dark) 0 else flags, flags)
    } else {
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (dark) 0 else (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
    }
}
