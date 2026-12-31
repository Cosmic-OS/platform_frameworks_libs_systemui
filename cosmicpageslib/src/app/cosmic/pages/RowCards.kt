package app.cosmic.pages

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import app.cosmic.glass.GlassDrawable

/** What an app knows about the rows of one of its lists. */
interface Rows {
    /** The part of [row] that stands on a card, which is all of it if there is no heading in it. Null if it stands on the sky. */
    fun cardOf(row: View): View?

    /** Whether a card begins with [row]. */
    fun begins(row: View): Boolean

    /** What stands at the start of [row] in line with the others, for the hairline above to begin there. */
    fun textOf(row: View): View? = null
}

/** Draws a [RowPanes] behind the rows of a [list], which keep [side] dp from its sides so that the shadow of a card has room. */
class RowCards @JvmOverloads constructor(list: RecyclerView, dresser: Dresser, private val rows: Rows, edge: Int = 0, private val side: Int = 0) : RecyclerView.ItemDecoration() {
    private val panes = RowPanes(list, dresser, rows, edge, -AROUND)

    init {
        list.addItemDecoration(this)
    }

    override fun getItemOffsets(out: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        out.setEmpty()
        out.left = (side * parent.resources.displayMetrics.density).toInt()
        out.right = out.left
        // A row with a heading of its own has room above its card already.
        if (rows.cardOf(view) !== view) return
        val at = parent.getChildAdapterPosition(view)
        out.top = ((if (at == 0) AROUND else if (rows.begins(view)) 2 * AROUND + 6 else 0) * parent.resources.displayMetrics.density).toInt()
        if (at == state.itemCount - 1) out.bottom = (AROUND * parent.resources.displayMetrics.density).toInt()
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        if (parent.childCount == 0) return
        val last = parent.getChildAt(parent.childCount - 1)
        panes.draw(canvas, parent.getChildAdapterPosition(parent.getChildAt(0)) > 0, parent.getChildAdapterPosition(last) < state.itemCount - 1)
    }
}

/** How far a card reaches beyond its first and its last row, in dp. */
private const val AROUND = 5

/**
 * One pane of glass behind each group of rows in any [list] of an app, with a hairline between them. The panes keep [edge]
 * from the sides of the list, and are [apart] dp smaller than their rows above and below, or larger if that is negative.
 */
class RowPanes @JvmOverloads constructor(private val list: ViewGroup, private val dresser: Dresser, private val rows: Rows, private val edge: Int = 0, apart: Int = 2) {
    private val panes = mutableListOf<GlassDrawable>()
    private val density = list.resources.displayMetrics.density
    private val beyond = (2 * PageLook.CORNER.value * density).toInt()
    private val gap = (apart * density).toInt()
    private val group = Rect()
    private val spot = Rect()
    private val hair = Paint().apply { strokeWidth = maxOf(1f, 0.5f * density) }

    init {
        dresser.wear(list) {
            panes.clear()
            hair.color = PageLook.cardInk(list.context) and 0xFFFFFF or (0x21 shl 24)
            list.invalidate()
        }
    }

    /** To be called before the rows are drawn. [goesUp] and [goesDown] say whether the list has more rows than there are now, above and below. */
    fun draw(canvas: Canvas, goesUp: Boolean, goesDown: Boolean) {
        val parent = list
        var count = 0
        group.setEmpty()
        for (i in 0 until parent.childCount) {
            val row = parent.getChildAt(i)
            val card = rows.cardOf(row)?.takeIf { it.height > 0 && it.isShown }
            if (card == null) {
                if (!group.isEmpty) pane(count++, canvas)
                continue
            }
            place(card, parent)
            spot.offset(0, row.translationY.toInt())
            val begins = rows.begins(row)
            if (begins && !group.isEmpty) pane(count++, canvas)
            if (!begins && !group.isEmpty) line(row, parent)
            // The rows above and below the ones that can be seen are not there, so the pane goes on past them.
            if (i == 0 && !begins && goesUp) spot.top -= beyond
            if (i == parent.childCount - 1 && row.bottom >= parent.height && goesDown) spot.bottom += beyond
            group.union(spot)
        }
        if (!group.isEmpty) pane(count, canvas)
    }

    /** Hairlines are drawn over the pane, which is only drawn once its size is known. */
    private val lines = mutableListOf<FloatArray>()

    private fun line(row: View, parent: ViewGroup) {
        val rtl = parent.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val y = spot.top.toFloat()
        var from = spot.left + 20 * density
        var to = spot.right - 20 * density
        val top = Rect(spot)
        rows.textOf(row)?.takeIf { it.isShown }?.let {
            place(it, parent)
            if (rtl) to = spot.right.toFloat() else from = spot.left.toFloat()
        }
        spot.set(top)
        lines += floatArrayOf(from, y, to, y)
    }

    private fun place(part: View, parent: ViewGroup) {
        spot.set(0, 0, part.width, part.height)
        parent.offsetDescendantRectToMyCoords(part, spot)
    }

    private fun pane(index: Int, canvas: Canvas) {
        if (index == panes.size) panes += PageLook.glass(list, dresser.sky.backdrop, dresser.theme)
        // Cards that stand above each other are as wide as each other, whatever their rows keep clear.
        if (edge > 0) {
            group.left = edge
            group.right = list.width - edge
        }
        // A little room between one card and the next.
        group.inset(0, gap)
        panes[index].bounds = group
        panes[index].draw(canvas)
        lines.forEach { canvas.drawLine(it[0], it[1], it[2], it[3], hair) }
        lines.clear()
        group.setEmpty()
    }
}
