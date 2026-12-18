package com.zenlauncher.zenmode.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import com.zenlauncher.zenmode.widget.art.WidgetKit
import com.zenlauncher.zenmode.widget.faces.Face
import com.zenlauncher.zenmode.widget.faces.FaceInput
import com.zenlauncher.zenmode.widget.faces.FaceResult
import com.zenlauncher.zenmode.widget.faces.FaceScope
import com.zenlauncher.zenmode.widget.faces.Hit
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Draws one widget face into a bitmap at the device's density, inside Android's bitmap budget.
 *
 * The budget (Android 17 behaviour changes): all the bitmaps one widget update carries may not
 * pass 6 × screen width × height bytes; past it the update throws at target 37. A face is one
 * ARGB bitmap of its own size, and a launcher may ask for two sizes (portrait and landscape),
 * so each face is held to a third of the budget, drawn at a lower scale only if it must be.
 *
 * A cell shorter than the height its rows were composed for (Pixel Launcher's near-square 2 × 2
 * is about 174 × 182dp, not 184 × 220) gets the same face drawn at the composed height and scaled
 * down to fit, so nothing overlaps; its tap targets and Quiet clock are scaled back with it.
 */
object WidgetRenderer {

    class Rendered(val bitmap: Bitmap, val face: FaceResult)

    @Synchronized
    fun render(
        context: Context,
        face: Face,
        input: FaceInput,
        density: Float,
        budgetBytes: Long = budget(context),
        /** How many faces share the budget: one per size the launcher draws. */
        faces: Int = 2
    ): Rendered {
        // One share per face, plus one spare: the RemoteViews limit counts every bitmap at once.
        val scale = scaleFor(input.w, input.h, density, budgetBytes / (faces.coerceAtLeast(1) + 1))
        val bitmap = Bitmap.createBitmap(
            (input.w * scale).roundToInt().coerceAtLeast(1),
            (input.h * scale).roundToInt().coerceAtLeast(1),
            Bitmap.Config.ARGB_8888
        )
        val fit = fitFor(input.h)
        val drawn = if (fit < 1f) {
            FaceInput(input.data, input.w / fit, input.h / fit, input.dark, input.backdrop, input.radius / fit, input.private, input.bloom)
        } else {
            input
        }
        val canvas = Canvas(bitmap)
        canvas.scale(scale * fit, scale * fit)
        canvas.clipPath(Path().apply {
            addRoundRect(RectF(0f, 0f, drawn.w, drawn.h), drawn.radius, drawn.radius, Path.Direction.CW)
        })
        val result = face.draw(FaceScope(WidgetKit(context), canvas, drawn, scale * fit))
        return Rendered(bitmap, if (fit < 1f) result.scaled(fit) else result)
    }

    /** How far a face drawn at its composed height must shrink to fit a cell [h] tall: 1 when it fits. */
    fun fitFor(h: Float): Float = (h / FaceScope.composedHeight(h)).coerceAtMost(1f)

    private fun FaceResult.scaled(f: Float) = FaceResult(
        description, tap,
        hits.map { Hit(RectF(it.rect.left * f, it.rect.top * f, it.rect.right * f, it.rect.bottom * f), it.action) },
        clock?.let { it.copy(x = it.x * f, y = it.y * f, w = it.w * f, h = it.h * f, size = it.size * f) },
        surface
    )

    /** The density to draw at: the device's, unless the bitmap would pass [maxBytes]. */
    fun scaleFor(w: Float, h: Float, density: Float, maxBytes: Long): Float {
        val bytesAtDensity = w * density * h * density * 4
        if (bytesAtDensity <= maxBytes) return density
        return sqrt(maxBytes / (w * h * 4)).coerceAtLeast(1f)
    }

    fun budget(context: Context): Long {
        val m = context.resources.displayMetrics
        return 6L * m.widthPixels * m.heightPixels
    }
}
