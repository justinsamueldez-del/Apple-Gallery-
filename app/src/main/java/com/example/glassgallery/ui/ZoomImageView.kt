package com.example.glassgallery.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import android.widget.ImageView
import androidx.appcompat.widget.AppCompatImageView
import kotlin.math.abs

/**
 * ImageView with pinch zoom, double-tap zoom, panning,
 * single-tap callback and swipe-down-to-dismiss (like the iPhone Photos viewer).
 */
class ZoomImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    var onSingleTap: (() -> Unit)? = null
    /** Reports how far the photo was dragged down (px), 0 when it snaps back. */
    var onDrag: ((Float) -> Unit)? = null
    var onDismiss: (() -> Unit)? = null

    private val drawMatrix = Matrix()
    private val rect = RectF()
    private var zoom = 1f              // 1 = fits the screen
    private val maxZoom = 5f

    private var lastX = 0f
    private var lastY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var verticalDrag = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var zoomAnimator: ValueAnimator? = null

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                zoomBy(detector.scaleFactor, detector.focusX, detector.focusY)
                return true
            }
        }
    )

    private val gestureDetector = GestureDetector(
        context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                onSingleTap?.invoke()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (zoom > 1.05f) animateZoomTo(1f, e.x, e.y) else animateZoomTo(2.5f, e.x, e.y)
                return true
            }
        }
    )

    init {
        scaleType = ImageView.ScaleType.MATRIX
    }

    override fun setImageDrawable(drawable: Drawable?) {
        super.setImageDrawable(drawable)
        fitToView()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToView()
    }

    fun resetZoom() {
        zoomAnimator?.cancel()
        animate().cancel()
        translationX = 0f
        translationY = 0f
        scaleX = 1f
        scaleY = 1f
        fitToView()
    }

    private fun fitToView() {
        val d = drawable ?: return
        val dw = d.intrinsicWidth.toFloat()
        val dh = d.intrinsicHeight.toFloat()
        if (dw <= 0f || dh <= 0f || width == 0 || height == 0) return
        val s = minOf(width / dw, height / dh)
        drawMatrix.reset()
        drawMatrix.postScale(s, s)
        drawMatrix.postTranslate((width - dw * s) / 2f, (height - dh * s) / 2f)
        zoom = 1f
        imageMatrix = drawMatrix
    }

    private fun zoomBy(factor: Float, focusX: Float, focusY: Float) {
        val newZoom = (zoom * factor).coerceIn(1f, maxZoom)
        val real = newZoom / zoom
        if (abs(real - 1f) < 0.0001f) return
        drawMatrix.postScale(real, real, focusX, focusY)
        zoom = newZoom
        fixTranslation()
        imageMatrix = drawMatrix
    }

    private fun animateZoomTo(target: Float, focusX: Float, focusY: Float) {
        zoomAnimator?.cancel()
        val start = zoom
        zoomAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220
            addUpdateListener {
                val t = it.animatedValue as Float
                val desired = start + (target - start) * t
                zoomBy(desired / zoom, focusX, focusY)
            }
            start()
        }
    }

    /** Keeps the photo inside the screen (or centered when smaller than it). */
    private fun fixTranslation() {
        val d = drawable ?: return
        rect.set(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        drawMatrix.mapRect(rect)
        val vw = width.toFloat()
        val vh = height.toFloat()
        var dx = 0f
        var dy = 0f
        if (rect.width() <= vw) {
            dx = (vw - rect.width()) / 2f - rect.left
        } else if (rect.left > 0f) {
            dx = -rect.left
        } else if (rect.right < vw) {
            dx = vw - rect.right
        }
        if (rect.height() <= vh) {
            dy = (vh - rect.height()) / 2f - rect.top
        } else if (rect.top > 0f) {
            dy = -rect.top
        } else if (rect.bottom < vh) {
            dy = vh - rect.bottom
        }
        drawMatrix.postTranslate(dx, dy)
    }

    private fun pan(dx: Float, dy: Float) {
        drawMatrix.postTranslate(dx, dy)
        fixTranslation()
        imageMatrix = drawMatrix

        // Let the pager swipe to the next photo when we hit a horizontal edge
        val d = drawable ?: return
        rect.set(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        drawMatrix.mapRect(rect)
        val atLeft = rect.left >= -0.5f
        val atRight = rect.right <= width + 0.5f
        val pushingOut = (dx > 0f && atLeft) || (dx < 0f && atRight)
        parent?.requestDisallowInterceptTouchEvent(!pushingOut)
    }

    private fun handleDismissDrag(event: MotionEvent) {
        val dyRaw = event.rawY - downRawY
        val dxRaw = event.rawX - downRawX
        if (!verticalDrag) {
            if (dyRaw > touchSlop && dyRaw > abs(dxRaw)) {
                verticalDrag = true
                parent?.requestDisallowInterceptTouchEvent(true)
            } else {
                return
            }
        }
        val dy = maxOf(dyRaw, 0f)
        val progress = (dy / height).coerceIn(0f, 1f)
        translationX = dxRaw
        translationY = dy
        scaleX = 1f - 0.25f * progress
        scaleY = scaleX
        onDrag?.invoke(dy)
    }

    private fun finishDrag(cancelled: Boolean) {
        val threshold = height * 0.15f
        if (!cancelled && translationY > threshold) {
            onDismiss?.invoke()
        } else {
            animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(180).start()
            onDrag?.invoke(0f)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                lastX = event.x
                lastY = event.y
                downRawX = event.rawX
                downRawY = event.rawY
                verticalDrag = false
                parent?.requestDisallowInterceptTouchEvent(zoom > 1.01f)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                verticalDrag = false
            }
            MotionEvent.ACTION_POINTER_UP -> {
                val remaining = if (event.actionIndex == 0) 1 else 0
                lastX = event.getX(remaining)
                lastY = event.getY(remaining)
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount == 1 && !scaleDetector.isInProgress) {
                    val dx = event.x - lastX
                    val dy = event.y - lastY
                    lastX = event.x
                    lastY = event.y
                    if (zoom > 1.01f) pan(dx, dy) else handleDismissDrag(event)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (verticalDrag) finishDrag(cancelled = false)
                verticalDrag = false
            }
            MotionEvent.ACTION_CANCEL -> {
                if (verticalDrag) finishDrag(cancelled = true)
                verticalDrag = false
            }
        }
        return true
    }
}
