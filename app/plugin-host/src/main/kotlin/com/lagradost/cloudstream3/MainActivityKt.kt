// SPDX-License-Identifier: GPL-3.0-or-later
@file:JvmName("MainActivityKt")
package com.lagradost.cloudstream3

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.FragmentActivity

/**
 * Compatibility shims matching CloudStream3's `MainActivityKt` static class expected by
 * compiled `.cs3` plugins (especially plugin settings sheets & companion helpers).
 */
val app: AppCompatActivity?
    get() = findAppCompatActivity()

fun getAppCompatActivity(): AppCompatActivity? = findAppCompatActivity()

fun isCastApiAvailable(): Boolean = false

fun hideKeyboard(view: View?) {
    if (view == null) return
    runCatching {
        val imm = view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}

fun hideKeyboard(activity: Activity?) {
    hideKeyboard(activity?.currentFocus ?: activity?.window?.decorView)
}

fun showToast(message: String?) {
    CommonActivity.showToast(message)
}

fun showToast(act: Activity?, message: String?) {
    CommonActivity.showToast(act, message)
}

private fun findAppCompatActivity(): AppCompatActivity? {
    var ctx: Context? = CommonActivity.activity ?: com.hikari.app.HikariApp.mainActivity
    while (ctx != null) {
        if (ctx is AppCompatActivity) return ctx
        ctx = (ctx as? ContextWrapper)?.baseContext
    }
    return com.hikari.app.HikariApp.mainActivity
}

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}
