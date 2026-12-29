package com.snaix.gitmark

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat
import androidx.lifecycle.lifecycleScope
import dev.oneuiproject.oneui.layout.ToolbarLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlin.math.min

class PictureActivity : PageActivity() {
    private val url by lazy { intent.getStringExtra("url")?.toHttpUrlOrNull() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bar.isExpandable = false
        bar.mainRoundedCorners = ToolbarLayout.MainRoundedCorners.NONE
        bar.setTitle(intent.getStringExtra("alt").orEmpty().ifBlank { getString(R.string.image_preview) })
        load()
    }

    private fun load() {
        val target = url ?: return finish()
        body.display(loading())
        lifecycleScope.launch {
            try {
                val bitmap = app.pictures.load(github, target)
                val image = ZoomView(this@PictureActivity).apply {
                    setImageBitmap(bitmap)
                    contentDescription = intent.getStringExtra("alt")?.takeIf(String::isNotBlank)
                        ?: getString(R.string.image_hint)
                }
                body.display(image)
                actions(
                    Command(R.string.zoom_in) { image.zoom(1.5f) },
                    Command(R.string.zoom_out) { image.zoom(1f / 1.5f) },
                    Command(R.string.fit_image) { image.fit() },
                    Command(R.string.copy_link) { copyText(target.toString()) },
                    Command(R.string.share) { share(target) },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                body.display(notice(R.string.image_failed, button = R.string.retry, click = ::load))
            }
        }
    }
}

private class ZoomView(context: Context) : AppCompatImageView(context) {
    private val transform = Matrix()
    private var factor = 1f
    private var base = 1f
    private var leftEdge = 0f
    private var topEdge = 0f
    private var clickLabel = 0
    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoom(detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    })
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapConfirmed(e: MotionEvent) = performClick()
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (factor > 1.05f) fit() else zoom(2.75f, e.x, e.y)
            return true
        }

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (!pinch.isInProgress) {
                leftEdge -= distanceX
                topEdge -= distanceY
                adjust()
            }
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
        setOnClickListener { if (factor > 1.05f) fit() else zoom(2f) }
    }

    // GestureDetector calls performClick in onSingleTapConfirmed after excluding a double tap.
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) fit()
    }

    fun fit() {
        base = min(width.toFloat() / drawable.intrinsicWidth, height.toFloat() / drawable.intrinsicHeight)
        factor = 1f
        leftEdge = 0f
        topEdge = 0f
        adjust()
    }

    fun zoom(ratio: Float, x: Float = width / 2f, y: Float = height / 2f) {
        val before = factor
        factor = (factor * ratio).coerceIn(1f, 8f)
        leftEdge = x - (x - leftEdge) * (factor / before)
        topEdge = y - (y - topEdge) * (factor / before)
        adjust()
    }

    private fun adjust() {
        val scale = base * factor
        val dx = width - drawable.intrinsicWidth * scale
        val dy = height - drawable.intrinsicHeight * scale
        leftEdge = if (dx >= 0) dx / 2 else leftEdge.coerceIn(dx, 0f)
        topEdge = if (dy >= 0) dy / 2 else topEdge.coerceIn(dy, 0f)
        transform.setScale(scale, scale)
        transform.postTranslate(leftEdge, topEdge)
        imageMatrix = transform
        val label = if (factor > 1.05f) R.string.fit_image else R.string.zoom_in
        if (clickLabel != label) {
            clickLabel = label
            ViewCompat.replaceAccessibilityAction(this, AccessibilityActionCompat.ACTION_CLICK,
                context.getString(label), null)
        }
    }
}
