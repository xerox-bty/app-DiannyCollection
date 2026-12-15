package com.example.mobile.util

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import com.example.mobile.R

/**
 * Helper terpusat untuk:
 * 1. Mendeteksi visibilitas soft keyboard secara konsisten di semua HP fisik (termasuk Samsung One UI)
 *    maupun Emulator dengan menggabungkan WindowInsetsCompat.Type.ime() + fallback OnGlobalLayoutListener.
 * 2. Menyembunyikan floating bottom navbar & FAB melayang saat keyboard muncul.
 * 3. Memberikan bottom padding dinamis pada container scroll agar tetap bisa di-scroll sampai paling bawah.
 * 4. Auto-scroll kotak input ke sepertiga atas layar saat mendapat fokus agar input & saran tidak tertutup keyboard.
 */
object KeyboardVisibilityHelper {

    interface Handle {
        fun detach()
    }

    fun markKeepKeyboardOnTap(vararg views: View?) {
        views.forEach { it?.setTag(R.id.tag_keep_keyboard, true) }
    }

    fun isMarkedKeepKeyboard(view: View?): Boolean {
        var current = view
        while (current != null) {
            if (current.getTag(R.id.tag_keep_keyboard) == true) return true
            current = current.parent as? View
        }
        return false
    }

    fun attach(
        rootView: View,
        viewsToHideOnKeyboard: List<View> = emptyList(),
        scrollContentToPad: View? = null,
        onVisibilityChanged: ((isOpen: Boolean, keyboardHeightPx: Int) -> Unit)? = null
    ): Handle {
        val ctx = rootView.context
        val basePaddingBottom = scrollContentToPad?.paddingBottom ?: 0
        var insetsImeVisible = false
        var insetsImeBottom = 0
        var lastAppliedOpen: Boolean? = null
        var lastAppliedPadding: Int = -1

        fun applyState() {
            val visibleRect = Rect()
            rootView.getWindowVisibleDisplayFrame(visibleRect)
            val decorHeight = rootView.rootView.height
            val keypadHeight = (decorHeight - visibleRect.bottom).coerceAtLeast(0)
            val fallbackHeight = (decorHeight - visibleRect.height()).coerceAtLeast(0)
            val measuredHeight = maxOf(keypadHeight, fallbackHeight)
            val globalImeVisible = decorHeight > 0 && measuredHeight > (decorHeight * 0.15f)

            val isKeyboardOpen = insetsImeVisible || globalImeVisible
            val effectiveKeyboardHeight = maxOf(insetsImeBottom, if (globalImeVisible) measuredHeight else 0)

            val targetVisibility = if (isKeyboardOpen) View.GONE else View.VISIBLE
            viewsToHideOnKeyboard.forEach { v ->
                if (v.visibility != targetVisibility) {
                    v.visibility = targetVisibility
                }
            }

            if (scrollContentToPad != null) {
                val windowAlreadyResized = decorHeight > 0 && (decorHeight - rootView.height) > (decorHeight * 0.15f)
                val targetPadding = when {
                    !isKeyboardOpen -> basePaddingBottom
                    windowAlreadyResized -> FormatUtils.dp(ctx, 48)
                    else -> effectiveKeyboardHeight + FormatUtils.dp(ctx, 28)
                }
                if (targetPadding != lastAppliedPadding) {
                    lastAppliedPadding = targetPadding
                    scrollContentToPad.setPadding(
                        scrollContentToPad.paddingLeft,
                        scrollContentToPad.paddingTop,
                        scrollContentToPad.paddingRight,
                        targetPadding
                    )
                }
            }

            if (lastAppliedOpen != isKeyboardOpen) {
                lastAppliedOpen = isKeyboardOpen
                onVisibilityChanged?.invoke(isKeyboardOpen, effectiveKeyboardHeight)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { _, insets ->
            insetsImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
            insetsImeBottom = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            applyState()
            insets
        }

        val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
            applyState()
        }
        rootView.viewTreeObserver.addOnGlobalLayoutListener(globalLayoutListener)

        val detachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                if (v.viewTreeObserver.isAlive) {
                    v.viewTreeObserver.removeOnGlobalLayoutListener(globalLayoutListener)
                }
                v.removeOnAttachStateChangeListener(this)
            }
        }
        rootView.addOnAttachStateChangeListener(detachListener)
        ViewCompat.requestApplyInsets(rootView)

        return object : Handle {
            override fun detach() {
                if (rootView.viewTreeObserver.isAlive) {
                    rootView.viewTreeObserver.removeOnGlobalLayoutListener(globalLayoutListener)
                }
                rootView.removeOnAttachStateChangeListener(detachListener)
            }
        }
    }

    /**
     * Menggulirkan NestedScrollView secara halus agar [anchorTopView] (label + kotak input)
     * berada di sepertiga atas layar saat [targetInput] mendapat fokus atau diklik.
     */
    fun attachAutoScrollOnFocus(
        scrollView: NestedScrollView,
        targetInput: View,
        anchorTopView: View = targetInput,
        topOffsetDp: Int = 64,
        onFocusChanged: ((Boolean) -> Unit)? = null
    ) {
        fun smoothScrollAnchorToTopThird() {
            val contentRoot = scrollView.getChildAt(0) as? ViewGroup ?: return
            if (!anchorTopView.isAttachedToWindow || !scrollView.isAttachedToWindow) return
            val rect = Rect()
            anchorTopView.getDrawingRect(rect)
            try {
                contentRoot.offsetDescendantRectToMyCoords(anchorTopView, rect)
            } catch (_: IllegalArgumentException) {
                return
            }
            val topMarginPx = FormatUtils.dp(scrollView.context, topOffsetDp)
            val targetY = (rect.top - topMarginPx).coerceAtLeast(0)
            scrollView.smoothScrollTo(0, targetY)
        }

        val scheduleScroll = {
            scrollView.postDelayed({ smoothScrollAnchorToTopThird() }, 180L)
            scrollView.postDelayed({ smoothScrollAnchorToTopThird() }, 360L)
        }

        targetInput.setOnFocusChangeListener { _, hasFocus ->
            onFocusChanged?.invoke(hasFocus)
            if (hasFocus) {
                scheduleScroll()
            }
        }
        targetInput.setOnClickListener {
            if (targetInput.hasFocus()) {
                scheduleScroll()
            }
        }
    }
}
