package com.github.handewo.neon

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.text.Layout
import android.view.View
import android.widget.TextView

/**
 * A grid of dots is drawn with a tile that repeats: one dot of it, as many times as there are dots.
 * That is one drawing, and every pixel gets exactly the color of the dot it is in. Lines drawn one
 * by one are not to be trusted with this: software drawing splits a line that is long, and leaves
 * part of a pixel bare where the two pieces meet, which shows as a lighter row where the line runs
 * over a lit dot.
 *
 * [screen] is a dot of the lit screen, with its gap lines in it. [gaps] is the gap lines alone, on
 * nothing: drawn over the lit dots of a text, they part them where a dot covers its own gap.
 * In both the lines are the last pixel column and row of the dot.
 */
internal object DotTiles {
    private val screens = mutableMapOf<Pair<DotScreen, Int>, Bitmap>()
    private val gaps = mutableMapOf<Pair<DotScreen, Int>, Bitmap>()

    /** Repeats a [bitmap] over whatever it paints, each pixel of the bitmap one pixel on the screen. */
    class Tiling internal constructor(bitmap: Bitmap) {
        val shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        val paint = Paint().apply {
            shader = this@Tiling.shader
            isFilterBitmap = false
            isDither = false
        }
    }

    fun screen(screen: DotScreen, pitch: Int): Tiling =
        Tiling(screens.getOrPut(screen to pitch) { tile(screen, pitch, lit = true) })

    fun gaps(screen: DotScreen, pitch: Int): Tiling =
        Tiling(gaps.getOrPut(screen to pitch) { tile(screen, pitch, lit = false) })

    private fun tile(screen: DotScreen, pitch: Int, lit: Boolean): Bitmap {
        val tile = Bitmap.createBitmap(pitch, pitch, Bitmap.Config.ARGB_8888)
        tile.eraseColor(if (lit) screen.background else 0)
        val line = IntArray(pitch) { screen.gaps }
        // The corner of the two lines is written twice, to the same color.
        tile.setPixels(line, 0, 1, pitch - 1, 0, 1, pitch)
        tile.setPixels(line, 0, pitch, 0, pitch - 1, pitch, 1)
        return tile
    }
}

/**
 * The lit screen of a dot-matrix style: the background color in every dot, and a thin line of the
 * gap color between them. Its bounds are the grid, which starts at their top left corner: a dot is
 * [pitch] pixels wide, and the lines are the last pixel column and row of each dot. So it belongs
 * to the view the dots are fixed to while the text moves over them: the content root of the
 * display, and a row of the history.
 */
class DotGridDrawable(private val screen: DotScreen, pitch: Int) : Drawable() {

    private val tiling = DotTiles.screen(screen, pitch)
    private val origin = Matrix()

    override fun draw(canvas: Canvas) {
        val bounds = bounds
        if (bounds.isEmpty) return
        // The grid starts where the bounds do.
        origin.setTranslate(bounds.left.toFloat(), bounds.top.toFloat())
        tiling.shader.setLocalMatrix(origin)
        canvas.drawRect(bounds, tiling.paint)
    }

    override fun setAlpha(alpha: Int) {
        tiling.paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        tiling.paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

/**
 * Draws a TextView's own picture as the dots of a fixed grid, the way a dot-matrix screen shows it.
 * Two views use it: the text of the display and the editor's text box. They measure and behave as
 * the TextViews they are; only their drawing goes through here, and only while a dot-matrix style
 * is on.
 *
 * The picture is the view's own: [drawContent] is `super.onDraw`, run on a small software canvas at
 * 1/[pitch] the size. That reuses all of a TextView's drawing, its padding, gravity and scrolling.
 * Each pixel of the small picture is one dot: on when the text covered at least half of it.
 *
 * The dots stay where the screen has them and the picture moves in whole dots, as on a real
 * screen. The picture is taken once, on the view's own grid. The display's text view slides under
 * its dots (translationX/Y), so every drawing finds where the view is in its [gridOwner] and moves
 * the picture to the nearest whole dot, by at most half a dot. That takes a drawing for every step
 * of the slide: a view that slides is drawn again by a hardware renderer only when it is
 * invalidated, and `DisplayActivity` asks for that with every step of the animation. The editor's box does not move but
 * scrolls its content, so that scroll is rounded to whole dots. The picture is made anew only when
 * the text, the size, the pitch or the rounded scroll changes, never because the view slides.
 *
 * A dot is drawn whole or not at all. The dots a view's edge cuts through are left out, so that
 * nothing shows a part of a dot. A view whose text can come up to its edge, as the display's line
 * does, has to be a dot wider than its text there, or it would lose the dots at its ends.
 */
class DotMatrixDrawing(private val view: TextView, private val drawContent: (Canvas) -> Unit) {

    /** The screen the dots belong to, or null while the text is drawn as it is. */
    var screen: DotScreen? = null
        set(value) {
            if (field == value) return
            field = value
            madeFor = null
            gaps = null
            view.invalidate()
        }

    /** The width of a dot, in pixels. */
    var pitch: Int = 2
        set(value) {
            if (field == value) return
            field = value
            madeFor = null
            gaps = null
            view.invalidate()
        }

    /**
     * The view the dots are fixed to while this one slides over it, or null when they are fixed to
     * this view itself.
     */
    var gridOwner: View? = null

    /** What the picture was made for. Any of these changed, and it is made again. */
    private data class Key(
        val layout: Layout,
        val width: Int,
        val height: Int,
        val pitch: Int,
        val scrollX: Int,
        val scrollY: Int
    )

    private var picture: Bitmap? = null
    private var canvas: Canvas? = null
    private var pixels = IntArray(0)
    private var madeFor: Key? = null
    private var gaps: DotTiles.Tiling? = null

    private val dots = Paint().apply {
        // Nearest neighbor, so that every dot is as sharp as every other.
        isFilterBitmap = false
        isDither = false
    }

    /**
     * To call from the view's onDraw. It draws the dots and returns true, and returns false when
     * there are none to draw, so that the view has to draw itself.
     */
    fun draw(canvas: Canvas): Boolean {
        val screen = screen ?: return false
        val layout = view.layout ?: return true
        val width = view.width
        val height = view.height
        if (width == 0 || height == 0) return true
        val p = pitch

        // The picture goes on the nearest whole dots of the grid it belongs to.
        val (originX, originY) = findOrigin()
        val moveX = DotMath.snap(originX, p)
        val moveY = DotMath.snap(originY, p)
        // The scroll of the content is in whole dots too.
        val scrollX = view.scrollX
        val scrollY = view.scrollY
        val dotsScrollX = scrollX + DotMath.snap(scrollX.toFloat(), p).toInt()
        val dotsScrollY = scrollY + DotMath.snap(scrollY.toFloat(), p).toInt()

        val key = Key(layout, width, height, p, dotsScrollX, dotsScrollY)
        if (key != madeFor) {
            makePicture(screen, key, scrollX, scrollY)
            madeFor = key
        }
        val bitmap = picture ?: return true

        canvas.save()
        // The canvas is in the pixels of the text, which lie as the view's real scroll puts them.
        // The picture is put where the view lies, as if nothing had scrolled.
        canvas.translate(moveX + scrollX, moveY + scrollY)
        // Only the dots the view shows whole. The view is the pixels `[-move, width - move)` here,
        // and the dot `i` of the picture is the pixels `[i * pitch - pitch, i * pitch)`.
        val columns = DotMath.dotsInside(-moveX, width - moveX, p)
        val rows = DotMath.dotsInside(-moveY, height - moveY, p)
        if (!columns.isEmpty() && !rows.isEmpty()) {
            val left = (columns.first * p - p).toFloat()
            val top = (rows.first * p - p).toFloat()
            val right = (columns.last * p).toFloat()
            val bottom = (rows.last * p).toFloat()
            canvas.clipRect(left, top, right, bottom)
            canvas.save()
            canvas.translate(-p.toFloat(), -p.toFloat())
            canvas.scale(p.toFloat(), p.toFloat())
            canvas.drawBitmap(bitmap, 0f, 0f, dots)
            canvas.restore()
            // The lines between the dots. The tile repeats from the first dot of the picture, so
            // they are where a lit dot ends.
            val lines = gaps ?: DotTiles.gaps(screen, p).also { gaps = it }
            canvas.drawRect(left, top, right, bottom, lines.paint)
        }
        canvas.restore()
        return true
    }

    /**
     * Where the top left corner of the view's box lies in the grid owner's coordinates, or at the
     * origin when the view is its own grid, which it is when no owner is named or the one named is
     * not above it. The view slides by a translation, and so may the views between it and the
     * owner, as the band of the vertical mode is moved and resized. The view's own scroll is not in
     * it: it moves the text in the view, not the view.
     */
    private fun findOrigin(): Pair<Float, Float> {
        val owner = gridOwner ?: return 0f to 0f
        var x = 0f
        var y = 0f
        var current: View? = view
        while (current != null && current !== owner) {
            val scrollX = if (current === view) 0 else current.scrollX
            val scrollY = if (current === view) 0 else current.scrollY
            x += current.left + current.translationX - scrollX
            y += current.top + current.translationY - scrollY
            current = current.parent as? View
        }
        return if (current === owner) x to y else 0f to 0f
    }

    /**
     * Makes the picture for [key]. The view is scrolled by the whole dots the picture asks for while
     * it is drawn, because a TextView clips its drawing to the window its scroll gives, and put
     * back at once.
     */
    private fun makePicture(screen: DotScreen, key: Key, scrollX: Int, scrollY: Int) {
        val p = key.pitch
        val columns = DotMath.cells(key.width, p)
        val rows = DotMath.cells(key.height, p)
        var bitmap = picture
        if (bitmap == null || bitmap.width != columns || bitmap.height != rows) {
            bitmap = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888)
            picture = bitmap
            canvas = Canvas(bitmap)
            pixels = IntArray(columns * rows)
        }
        bitmap.eraseColor(0)

        view.scrollTo(key.scrollX, key.scrollY)
        try {
            val small = canvas ?: return
            small.save()
            small.scale(1f / p, 1f / p)
            // A TextView draws its text where the canvas is scrolled to, so the small canvas is
            // given that scroll back, and is moved a dot: the pixel (0, 0) of the picture is the
            // dot that ends where the view begins.
            small.translate(p - key.scrollX.toFloat(), p - key.scrollY.toFloat())
            drawContent(small)
            small.restore()
        } finally {
            view.scrollTo(scrollX, scrollY)
        }

        // A dot is on when the text covered at least half of it. The text is drawn in an opaque
        // color, so what a pixel is covered is its alpha.
        bitmap.getPixels(pixels, 0, columns, 0, 0, columns, rows)
        val color = screen.dots
        for (i in pixels.indices) {
            pixels[i] = if (pixels[i] ushr 24 >= HALF) color else 0
        }
        bitmap.setPixels(pixels, 0, columns, 0, 0, columns, rows)
    }

    private companion object {
        /** Half of the alpha there is. */
        private const val HALF = 128
    }
}
