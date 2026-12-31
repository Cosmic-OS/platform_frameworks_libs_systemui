package app.cosmic.pages

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import android.view.View
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import app.cosmic.glass.Backdrop

/** Holds what goes on below bars of glass, such as a long list, so that they show it. The bars stand beside this and not in it. */
class KeptFrame @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {
    val backdrop = Backdrop()

    /** The sky behind it, which the bars show too. */
    var under: Backdrop? = null
        set(value) {
            field = value
            invalidate()
        }

    // A list that scrolls only moves its rows, without being drawn.
    private val onScroll = ViewTreeObserver.OnScrollChangedListener { invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnScrollChangedListener(onScroll)
        under?.watch(this)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnScrollChangedListener(onScroll)
        super.onDetachedFromWindow()
    }

    @SuppressLint("MissingSuperCall")
    override fun onDescendantInvalidated(child: View, target: View) {
        super.onDescendantInvalidated(child, target)
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) =
        backdrop.record(canvas, this, width, height, resources.displayMetrics.density, under) { super.dispatchDraw(it) }
}
