/*
 * Copyright (C) 2026 InterTune
 *
 * SPDX-License-Identifier: GPL-3.0
 */

package com.dd3boh.outertune.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.StringRes

/**
 * Every toast of the app, one at a time: a new one takes the place of the one showing.
 *
 * Android queues an app's toasts and shows each for its whole length, one after the other, so a
 * quick run of them (a radio that failed, the retry, a skip) went on talking for seconds after
 * what it was about. The newest is the one that matters (his word, 4 Nov 2026).
 *
 * Made with the application's context, so the toast kept here until the next one holds no screen.
 * Made on the main thread, whatever thread asks for it: Android closes the app when a toast is made
 * on a thread with no looper (#74), and a guest's Play next in a folder's menu asked from the
 * database's IO thread (28 Nov 2026). Asked from another thread, it is posted to the main looper
 * ([onMain], ToastOnMainThreadTest).
 */
object Toaster {
    private var showing: Toast? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }

    fun show(context: Context, text: CharSequence?, duration: Int = Toast.LENGTH_SHORT) {
        val app = context.applicationContext ?: context
        onMain(Looper.myLooper() == Looper.getMainLooper(), { main.post(it) }) {
            val toast = Toast.makeText(app, text, duration)
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.N_MR1) SafeToast.guard(toast)
            synchronized(this) {
                showing?.cancel()
                showing = toast
            }
            toast.show()
        }
    }

    fun show(context: Context, @StringRes text: Int, duration: Int = Toast.LENGTH_SHORT) =
        show(context, context.getString(text), duration)

    /** [block] at once on the main thread ([onMainThread]); from any other, handed to [post] for the main looper. */
    internal fun onMain(onMainThread: Boolean, post: (Runnable) -> Unit, block: () -> Unit) {
        if (onMainThread) block() else post(Runnable { block() })
    }
}

/**
 * Android 7.1's toast closes the app when its window comes too late (#480, #489: BadTokenException in Toast$TN.handleShow on
 * a ZTE 701ZT, 7.1.2, Android's frames only). The system gives a toast's window a token for as long as the toast lasts, and a
 * main thread busy past that hands the toast a dead one; Android 8 lets that go by itself. On 7.1 the toast's view gets a
 * context whose window manager lets that one failure go: the toast isn't shown, and nothing closes. The view's mContext is
 * set by reflection, as 7.1 reads the window manager from it (View.getContext().getApplicationContext()); nothing blocks
 * that before Android 9.
 */
internal object SafeToast {
    // Called on 7.1 only (Toaster.show), where nothing blocks the field; lint can't see that condition from here.
    @SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi", "BlockedPrivateApi")
    fun guard(toast: Toast) {
        @Suppress("DEPRECATION") val view = toast.view ?: return
        runCatching {
            View::class.java.getDeclaredField("mContext").apply { isAccessible = true }.set(view, SafeContext(view.context))
        }.onFailure { Log.w(TAG, "Could not guard the toast on Android 7.1", it) }
    }

    private const val TAG = "Toaster"

    private class SafeContext(base: Context) : ContextWrapper(base) {
        override fun getApplicationContext(): Context = WindowContext(baseContext.applicationContext ?: baseContext)
    }

    private class WindowContext(base: Context) : ContextWrapper(base) {
        override fun getSystemService(name: String): Any? =
            if (name == Context.WINDOW_SERVICE) SafeWindowManager(baseContext.getSystemService(name) as WindowManager)
            else super.getSystemService(name)
    }

    /**
     * The phone's window manager with addView letting its one failure go. `by` hands on what 7.1 has (addView, removeView,
     * updateViewLayout, removeViewImmediate, getDefaultDisplay); the newer methods it can't reach are never asked for there.
     */
    private class SafeWindowManager(private val base: WindowManager) : WindowManager by base {
        override fun addView(view: View, params: ViewGroup.LayoutParams) {
            try {
                base.addView(view, params)
            } catch (e: WindowManager.BadTokenException) {
                Log.w(TAG, "The toast came too late for its window (Android 7.1): not shown", e)
            }
        }
    }
}
