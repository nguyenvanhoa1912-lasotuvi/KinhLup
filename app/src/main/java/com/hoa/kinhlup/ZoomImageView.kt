package com.hoa.kinhlup

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.widget.ImageView
import kotlin.math.min

/**
 * ImageView hien thi anh "dung hinh", cho phep phong to (2 ngon) toi 10 lan va keo de xem.
 * Cham 2 lan: phong to x2.5 / tro ve vua man hinh.
 */
class ZoomImageView(context: Context, attrs: AttributeSet?) : ImageView(context, attrs) {

    private val drawMatrix = Matrix()
    private var curScale = 1f
    private val maxScale = 10f

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val newScale = (curScale * detector.scaleFactor).coerceIn(1f, maxScale)
                val factor = newScale / curScale
                curScale = newScale
                drawMatrix.postScale(factor, factor, detector.focusX, detector.focusY)
                clampAndApply()
                return true
            }
        })

    private val gestureDetector = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(
                e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float
            ): Boolean {
                drawMatrix.postTranslate(-distanceX, -distanceY)
                clampAndApply()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (curScale > 1.5f) {
                    fitToView()
                } else {
                    val target = 2.5f
                    val factor = target / curScale
                    curScale = target
                    drawMatrix.postScale(factor, factor, e.x, e.y)
                    clampAndApply()
                }
                return true
            }
        })

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageBitmap(bm: Bitmap?) {
        super.setImageBitmap(bm)
        post { fitToView() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fitToView()
    }

    fun fitToView() {
        val d = drawable ?: return
        if (width == 0 || height == 0) return
        val dw = d.intrinsicWidth.toFloat()
        val dh = d.intrinsicHeight.toFloat()
        if (dw <= 0f || dh <= 0f) return
        val s = min(width / dw, height / dh)
        drawMatrix.reset()
        drawMatrix.postScale(s, s)
        drawMatrix.postTranslate((width - dw * s) / 2f, (height - dh * s) / 2f)
        curScale = 1f
        imageMatrix = drawMatrix
    }

    private fun clampAndApply() {
        val d = drawable ?: return
        val rect = RectF(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        drawMatrix.mapRect(rect)
        var dx = 0f
        var dy = 0f
        if (rect.width() <= width) {
            dx = (width - rect.width()) / 2f - rect.left
        } else if (rect.left > 0) {
            dx = -rect.left
        } else if (rect.right < width) {
            dx = width - rect.right
        }
        if (rect.height() <= height) {
            dy = (height - rect.height()) / 2f - rect.top
        } else if (rect.top > 0) {
            dy = -rect.top
        } else if (rect.bottom < height) {
            dy = height - rect.bottom
        }
        drawMatrix.postTranslate(dx, dy)
        imageMatrix = drawMatrix
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) gestureDetector.onTouchEvent(event)
        return true
    }
}
