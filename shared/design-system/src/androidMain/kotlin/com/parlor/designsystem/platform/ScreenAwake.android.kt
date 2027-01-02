package com.parlor.designsystem.platform

import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import java.lang.ref.WeakReference
import java.util.WeakHashMap

@Composable
actual fun rememberScreenAwakeHost(): ScreenAwakeHost {
    val view = LocalView.current
    return remember(view) { AndroidScreenAwakeHost(view) }
}

private object ViewAwakeLeases {
    private val pools = WeakHashMap<View, ScreenAwakeLeases>()

    fun forView(view: View): ScreenAwakeLeases = pools.getOrPut(view) {
        val reference = WeakReference(view)
        ScreenAwakeLeases(
            read = { reference.get()?.keepScreenOn == true },
            write = { enabled -> reference.get()?.keepScreenOn = enabled },
        )
    }
}

private class AndroidScreenAwakeHost(private val view: View) : ScreenAwakeHost {
    private val leases = ViewAwakeLeases.forView(view)
    private val owner = Any()
    private var prepared = false
    private var requested = false
    private var closed = false
    private var observer: ViewTreeObserver? = null
    private val focusListener = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
        if (focused) update() else leases.release(owner)
    }
    private val attachmentListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            observeFocus()
            update()
        }

        override fun onViewDetachedFromWindow(view: View) {
            removeFocusObserver()
            leases.release(owner)
        }
    }

    override fun prepare() {
        if (closed || prepared) return
        prepared = true
        view.addOnAttachStateChangeListener(attachmentListener)
        if (view.isAttachedToWindow) observeFocus()
    }

    private fun observeFocus() {
        if (closed || !view.isAttachedToWindow) return
        val current = view.viewTreeObserver
        if (!current.isAlive || observer === current) return
        removeFocusObserver()
        observer = current.also { it.addOnWindowFocusChangeListener(focusListener) }
    }

    private fun removeFocusObserver() {
        val tracked = observer ?: return
        observer = null
        val target = tracked.takeIf { it.isAlive } ?: view.viewTreeObserver.takeIf { it.isAlive }
        target?.removeOnWindowFocusChangeListener(focusListener)
    }

    override fun setEnabled(enabled: Boolean) {
        if (closed) return
        requested = enabled
        update()
    }

    private fun update() {
        if (closed || !requested) {
            leases.release(owner)
            return
        }
        val isVisible = view.isAttachedToWindow &&
            view.hasWindowFocus() &&
            view.windowVisibility == View.VISIBLE
        if (isVisible) {
            leases.acquire(owner)
        } else {
            leases.release(owner)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        requested = false
        leases.release(owner)
        removeFocusObserver()
        view.removeOnAttachStateChangeListener(attachmentListener)
    }
}
