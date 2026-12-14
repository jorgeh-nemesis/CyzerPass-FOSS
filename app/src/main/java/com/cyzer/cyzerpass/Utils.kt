package com.cyzer.cyzerpass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.fragment.app.FragmentActivity

fun findActivity(context: Context): FragmentActivity? {
    var currentContext = context
    while (currentContext is ContextWrapper) {
        if (currentContext is FragmentActivity) {
            return currentContext
        }
        currentContext = currentContext.baseContext
    }
    return null
}

/**
 * Blocks screenshots and task-switcher previews for a sensitive screen.
 * Debug builds keep the opt-out so promo/dev captures remain possible; every
 * release build applies it unconditionally.
 */
fun Activity.applySecureWindowFlag() {
    if (!BuildConfig.DEBUG) {
        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
    }
}
