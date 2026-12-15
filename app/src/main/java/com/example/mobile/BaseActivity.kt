package com.example.mobile

import android.app.Dialog
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.appcompat.app.AppCompatActivity
import com.example.mobile.util.KeyboardVisibilityHelper
import kotlin.math.hypot

/**
 * BaseActivity menyediakan perilaku UX keyboard global di seluruh aplikasi DICORA:
 * 1. Menutup soft keyboard HANYA saat pengguna melakukan ketukan diam (ACTION_UP dengan jarak
 *    perpindahan <= scaledTouchSlop) di luar EditText aktif — TIDAK mematikan keyboard saat scroll/drag,
 *    berpindah ke EditText lain, atau mengetuk daftar saran/tombol clear yang ditandai keep-keyboard.
 * 2. Helper attachKeyboardNavbarHider yang menggabungkan WindowInsetsCompat.Type.ime() +
 *    OnGlobalLayoutListener agar floating bottom navbar & FAB tidak pernah ikut naik di semua HP.
 */
open class BaseActivity : AppCompatActivity() {

    private var touchDownX: Float = 0f
    private var touchDownY: Float = 0f
    private var touchDownFocusedEditText: EditText? = null

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchDownX = ev.rawX
                touchDownY = ev.rawY
                touchDownFocusedEditText = currentFocus as? EditText
                return super.dispatchTouchEvent(ev)
            }
            MotionEvent.ACTION_CANCEL -> {
                touchDownFocusedEditText = null
                return super.dispatchTouchEvent(ev)
            }
            MotionEvent.ACTION_UP -> {
                val handled = super.dispatchTouchEvent(ev)
                val downFocus = touchDownFocusedEditText
                touchDownFocusedEditText = null

                if (downFocus != null) {
                    val distance = hypot(
                        (ev.rawX - touchDownX).toDouble(),
                        (ev.rawY - touchDownY).toDouble()
                    )
                    val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
                    if (distance <= touchSlop) {
                        val newFocus = currentFocus
                        // Jika fokus baru saja berpindah ke EditText lain, biarkan keyboard tetap terbuka
                        if (newFocus !== downFocus && newFocus is EditText) {
                            return handled
                        }
                        val rawX = ev.rawX.toInt()
                        val rawY = ev.rawY.toInt()
                        val editRect = Rect()
                        downFocus.getGlobalVisibleRect(editRect)
                        if (!editRect.contains(rawX, rawY)) {
                            val tappedView = findDeepestVisibleViewAt(window.decorView, rawX, rawY)
                            val isException = tappedView is EditText ||
                                KeyboardVisibilityHelper.isMarkedKeepKeyboard(tappedView)
                            if (!isException) {
                                downFocus.clearFocus()
                                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                imm?.hideSoftInputFromWindow(downFocus.windowToken, 0)
                            }
                        }
                    }
                }
                return handled
            }
            else -> return super.dispatchTouchEvent(ev)
        }
    }

    protected fun attachKeyboardNavbarHider(
        rootView: View,
        bottomNavView: View?,
        scrollContentToPad: View? = null,
        extraFloatingViewsToHide: List<View> = emptyList()
    ): KeyboardVisibilityHelper.Handle {
        val viewsToHide = buildList {
            if (bottomNavView != null) add(bottomNavView)
            addAll(extraFloatingViewsToHide)
        }
        return KeyboardVisibilityHelper.attach(
            rootView = rootView,
            viewsToHideOnKeyboard = viewsToHide,
            scrollContentToPad = scrollContentToPad
        )
    }

    companion object {
        private fun findDeepestVisibleViewAt(root: View, rawX: Int, rawY: Int): View? {
            if (root.visibility != View.VISIBLE) return null
            val rect = Rect()
            if (!root.getGlobalVisibleRect(rect) || !rect.contains(rawX, rawY)) return null
            if (root is ViewGroup) {
                for (i in root.childCount - 1 downTo 0) {
                    val hit = findDeepestVisibleViewAt(root.getChildAt(i), rawX, rawY)
                    if (hit != null) return hit
                }
            }
            return root
        }

        /**
         * Menerapkan perilaku tutup keyboard drag-safe pada Dialog/BottomSheet
         * (hanya menutup saat ACTION_UP dengan perpindahan <= touchSlop di luar EditText).
         */
        fun enableTapOutsideDismissKeyboard(dialog: Dialog, rootView: View) {
            var downX = 0f
            var downY = 0f
            var downFocus: EditText? = null
            val touchSlop = ViewConfiguration.get(rootView.context).scaledTouchSlop

            rootView.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        downFocus = dialog.currentFocus as? EditText
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        downFocus = null
                    }
                    MotionEvent.ACTION_UP -> {
                        val focused = downFocus
                        downFocus = null
                        if (focused != null) {
                            val dist = hypot((event.rawX - downX).toDouble(), (event.rawY - downY).toDouble())
                            if (dist <= touchSlop) {
                                val outRect = Rect()
                                focused.getGlobalVisibleRect(outRect)
                                val rawX = event.rawX.toInt()
                                val rawY = event.rawY.toInt()
                                if (!outRect.contains(rawX, rawY)) {
                                    val hit = findDeepestVisibleViewAt(rootView, rawX, rawY)
                                    val keep = hit is EditText || KeyboardVisibilityHelper.isMarkedKeepKeyboard(hit)
                                    if (!keep) {
                                        focused.clearFocus()
                                        val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                                        imm?.hideSoftInputFromWindow(focused.windowToken, 0)
                                    }
                                }
                            }
                        }
                    }
                }
                false
            }
        }
    }
}
