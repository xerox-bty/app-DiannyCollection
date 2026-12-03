package com.example.mobile.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class HsvSaturationValueView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#D4DCE5")
        strokeWidth = 2f * resources.displayMetrics.density
    }
    private val selectorOuterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 3f * resources.displayMetrics.density
    }
    private val selectorInnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#0D222F")
        strokeWidth = 1.5f * resources.displayMetrics.density
    }
    private val cornerRadius = 14f * resources.displayMetrics.density
    private val selectorRadius = 10f * resources.displayMetrics.density

    private var hue: Float = 0f
    private var sat: Float = 1f
    private var value: Float = 1f
    private var shaderDirty = true

    var onSatValChanged: ((Float, Float) -> Unit)? = null

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun setHue(newHue: Float) {
        hue = newHue.coerceIn(0f, 360f)
        shaderDirty = true
        invalidate()
    }

    fun setSatVal(newSat: Float, newVal: Float) {
        sat = newSat.coerceIn(0f, 1f)
        value = newVal.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        shaderDirty = true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (rect.width() <= 0f || rect.height() <= 0f) return

        if (shaderDirty) {
            val hueColor = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
            val satShader = LinearGradient(
                rect.left, rect.top, rect.right, rect.top,
                Color.WHITE, hueColor, Shader.TileMode.CLAMP
            )
            val valShader = LinearGradient(
                rect.left, rect.top, rect.left, rect.bottom,
                Color.WHITE, Color.BLACK, Shader.TileMode.CLAMP
            )
            paint.shader = ComposeShader(satShader, valShader, PorterDuff.Mode.MULTIPLY)
            shaderDirty = false
        }

        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, paint)
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)

        val cx = (rect.left + sat * rect.width()).coerceIn(selectorRadius, rect.width() - selectorRadius)
        val cy = (rect.top + (1f - value) * rect.height()).coerceIn(selectorRadius, rect.height() - selectorRadius)
        canvas.drawCircle(cx, cy, selectorRadius, selectorOuterPaint)
        canvas.drawCircle(cx, cy, selectorRadius + 1.5f * resources.displayMetrics.density, selectorInnerPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (rect.width() > 0f && rect.height() > 0f) {
                    sat = ((event.x - rect.left) / rect.width()).coerceIn(0f, 1f)
                    value = (1f - (event.y - rect.top) / rect.height()).coerceIn(0f, 1f)
                    invalidate()
                    onSatValChanged?.invoke(sat, value)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

class HueSliderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val barRect = RectF()
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbFillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
        strokeWidth = 3f * resources.displayMetrics.density
    }
    private val thumbOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.parseColor("#0D222F")
        strokeWidth = 1.5f * resources.displayMetrics.density
    }
    private val thumbRadius = 12f * resources.displayMetrics.density
    private val barHeight = 14f * resources.displayMetrics.density

    private var hue: Float = 0f

    var onHueChanged: ((Float) -> Unit)? = null

    fun setHue(newHue: Float) {
        hue = newHue.coerceIn(0f, 360f)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val pad = thumbRadius + 2f * resources.displayMetrics.density
        val top = (h - barHeight) / 2f
        barRect.set(pad, top, (w - pad).coerceAtLeast(pad + 1f), top + barHeight)
        val hueColors = IntArray(7) { i -> Color.HSVToColor(floatArrayOf(i * 60f, 1f, 1f)) }
        barPaint.shader = LinearGradient(
            barRect.left, barRect.top, barRect.right, barRect.top,
            hueColors, null, Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (barRect.width() <= 0f) return
        val radius = barHeight / 2f
        canvas.drawRoundRect(barRect, radius, radius, barPaint)

        val cx = barRect.left + (hue / 360f) * barRect.width()
        val cy = barRect.centerY()
        thumbFillPaint.color = Color.HSVToColor(floatArrayOf(hue, 1f, 1f))
        canvas.drawCircle(cx, cy, thumbRadius, thumbFillPaint)
        canvas.drawCircle(cx, cy, thumbRadius, thumbStrokePaint)
        canvas.drawCircle(cx, cy, thumbRadius + 1.5f * resources.displayMetrics.density, thumbOutlinePaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (barRect.width() > 0f) {
                    val ratio = ((event.x - barRect.left) / barRect.width()).coerceIn(0f, 1f)
                    hue = ratio * 360f
                    invalidate()
                    onHueChanged?.invoke(hue)
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
