package app.cosmic.pages

import android.R.attr.state_first
import android.R.attr.state_last
import android.R.attr.state_single
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import app.cosmic.glass.Backdrop
import app.cosmic.glass.GlassDrawable
import app.cosmic.world.PhoneTheme

/** One pane of glass behind each group of settings, with a hairline between its rows. Rows of a group stand close together, and groups apart. */
class GlassGroups(private val list: RecyclerView, private val backdrop: Backdrop, private var theme: PhoneTheme) : RecyclerView.ItemDecoration() {
    private val panes = mutableListOf<GlassDrawable>()
    private val density = list.resources.displayMetrics.density
    private val near = 6 * density
    private val beyond = (2 * PageLook.CORNER.value * density).toInt()
    private val group = Rect()
    private val hair = Paint().apply { strokeWidth = maxOf(1f, 0.5f * density) }

    /** Room above the first row, for the planet of a page. */
    var above = 0
        set(value) {
            if (field == value) return
            field = value
            list.invalidateItemDecorations()
        }

    init {
        paint()
    }

    fun follow(next: PhoneTheme) {
        theme = next
        panes.clear()
        paint()
        list.invalidate()
    }

    private fun paint() {
        hair.color = PageLook.cardInk(list.context) and 0xFFFFFF or (0x21 shl 24)
    }

    override fun getItemOffsets(out: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val at = parent.getChildAdapterPosition(view)
        out.set(0, if (at == 0) (if (above == 0 && view.background != null) (GAP * density).toInt() else above) else if (at > 0 && isNext(view, at)) (GAP * density).toInt() else 0, 0, 0)
    }

    /** Whether a group begins right after another. A heading, or the room of one without a title, would be between them. */
    private fun isNext(row: View, at: Int): Boolean {
        val states = row.drawableState
        if (row.background == null || state_first !in states && state_single !in states) return false
        val rows = list.adapter as? PreferenceGroupAdapter ?: return false
        return rows.getItem(at - 1) !is PreferenceCategory && rows.getItem(at) !is PreferenceCategory
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        var count = 0
        var isOver = true
        group.setEmpty()
        val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        for (i in 0 until parent.childCount) {
            val row = parent.getChildAt(i)
            // Headers and the room between groups have no background.
            if (!isRow(row)) {
                if (!group.isEmpty) pane(count++, canvas)
                isOver = true
                continue
            }
            val states = row.drawableState
            val first = state_first in states || state_single in states
            val top = row.top + row.translationY.toInt()
            if (!group.isEmpty && (first || isOver || top - group.bottom > near)) pane(count++, canvas)
            // The rows above and below the ones that can be seen are not there, so the pane goes on past them.
            if (group.isEmpty && !first && i == 0 && parent.getChildAdapterPosition(row) > 0) group.set(row.left, top - beyond, row.right, top)
            group.union(row.left, top, row.right, top + row.height)
            if (i == parent.childCount - 1 && state_last !in states && state_single !in states && row.bottom > parent.height) group.bottom += beyond
            isOver = state_last in states || state_single in states
        }
        if (!group.isEmpty) pane(count, canvas)
        for (i in 0 until parent.childCount - 1) {
            val row = parent.getChildAt(i)
            val next = parent.getChildAt(i + 1)
            if (!isRow(row) || !isRow(next) || next.top - row.bottom > near) continue
            if (state_last in row.drawableState || state_single in row.drawableState || state_first in next.drawableState || state_single in next.drawableState) continue
            val y = (row.bottom + next.top) / 2f + row.translationY
            val text = row.findViewById<View>(android.R.id.title)?.takeIf { it.isShown }
            val inset = (text?.let { startIn(it, row, rtl) } ?: 0f).coerceAtLeast(EDGE * density + 16 * density)
            val far = (EDGE + 16) * density
            if (rtl) canvas.drawLine(row.left + far, y, row.right - inset, y, hair) else canvas.drawLine(row.left + inset, y, row.right - far, y, hair)
        }
    }

    private fun startIn(view: View, row: View, rtl: Boolean): Float {
        var x = 0
        var at = view
        while (at !== row) {
            x += at.left
            at = at.parent as? View ?: return 0f
        }
        return (if (rtl) row.width - x - view.width else x).toFloat()
    }

    private fun isRow(row: View) = row.background != null && row.height > 0 && row.visibility == View.VISIBLE && !isHeading(row)

    /** Headings of apps that don't have the rows of Settings look like something that can be touched. */
    private fun isHeading(row: View): Boolean {
        val at = list.getChildAdapterPosition(row)
        return at >= 0 && (list.adapter as? PreferenceGroupAdapter)?.getItem(at) is PreferenceCategory
    }

    /** Whether there will be a pane behind [row], which may not have its place yet. */
    fun isOnPane(row: View) = row.background != null && !isHeading(row)

    /** Gives what is in [row] room beside the edges of its pane, if the app has not done that itself. True if it had to. */
    fun room(row: View): Boolean {
        val rtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val parts = listOf(android.R.id.icon, android.R.id.title).mapNotNull { row.findViewById<View>(it) }.filter { it.isShown && it.width > 0 }
        if (parts.isEmpty() || row.width == 0) return false
        val edge = (EDGE * density).toInt()
        val beside = if (row.left < edge && row.right > list.width - edge) edge else 0
        val now = parts.minOf { startIn(it, row, rtl) }
        val least = beside + 8 * density
        val start = if (now >= least) 0 else (beside + (if (isHeading(row)) 4 else 18) * density - now).toInt()
        // Switches stand at the end, and texts reach as far as what they are in.
        val ends = listOfNotNull(
            row.findViewById<View>(android.R.id.widget_frame)?.takeIf { it.isShown && it.width > 0 }?.let { row.width - startIn(it, row, false) - it.width to startIn(it, row, false) },
            (row.findViewById<View>(android.R.id.title)?.parent as? View)?.takeIf { it !== row && it.isShown }?.let { row.width - startIn(it, row, false) - it.width + it.paddingRight to startIn(it, row, false) + it.paddingLeft },
        ).map { if (rtl) it.second else it.first }
        val far = ends.minOrNull() ?: row.paddingEnd.toFloat()
        val end = if (far >= least) 0 else (beside + 18 * density - far).toInt()
        if (start == 0 && end == 0) return false
        row.setPaddingRelative(row.paddingStart + start, row.paddingTop, row.paddingEnd + end, row.paddingBottom)
        return true
    }

    private fun pane(index: Int, canvas: Canvas) {
        if (index == panes.size) panes += PageLook.glass(list, backdrop, theme)
        val edge = (EDGE * density).toInt()
        // Rows reach from side to side and keep clear of the edges themselves.
        if (group.left < edge && group.right > list.width - edge) group.inset(edge, 0)
        panes[index].bounds = group
        panes[index].draw(canvas)
        group.setEmpty()
    }

    private companion object {
        /** How far groups keep from the sides of the screen, in dp. */
        const val EDGE = 16f

        /** The room between two groups without a heading, in dp. */
        const val GAP = 10f
    }
}
