package br.com.calculacorrida

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.ColorFilter
import android.graphics.PixelFormat
import android.view.View

/** A static, accessible semicircle. No animations or live reader work run in onDraw. */
class CockpitGaugeView(context: Context, private val title: String, private val amount: Double?,
    private val target: Double, private val accent: Int) : View(context) {
    private val colors = AppAppearance.palette(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = RectF()
    private val density = resources.displayMetrics.density
    private val scaled = resources.displayMetrics.scaledDensity
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "$title: ${CockpitMetric.value(amount)}. Referência: ${CockpitMetric.value(target)}. Projeção bruta da oferta."
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val center = width / 2f
        val radius = minOf(width / 2f - 12 * density, height * .75f - 12 * density).coerceAtLeast(1f)
        val baseline = radius + 12 * density
        arc.set(center - radius, baseline - radius, center + radius, baseline + radius)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 9 * density; paint.strokeCap = Paint.Cap.ROUND
        paint.color = colors.input
        canvas.drawArc(arc, 180f, 180f, false, paint)
        paint.color = accent
        val progress = CockpitMetric.progress(amount, target)
        if (progress > 0) canvas.drawArc(arc, 180f, progress * 180f, false, paint)
        paint.style = Paint.Style.FILL; paint.strokeCap = Paint.Cap.BUTT
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = minOf(14 * scaled, radius * .2f); paint.color = colors.text
        canvas.drawText(title, center, baseline - radius * .48f, paint)
        paint.typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
        val text = CockpitMetric.value(amount)
        paint.textSize = minOf(35 * scaled, radius * .47f)
        if (paint.measureText(text) > radius * 1.6f) paint.textSize *= radius * 1.6f / paint.measureText(text)
        paint.color = colors.gold
        canvas.drawText(text, center, baseline - radius * .07f, paint)
        paint.typeface = Typeface.DEFAULT; paint.textSize = minOf(11 * scaled, radius * .15f)
        paint.color = colors.muted
        canvas.drawText("Meta ${CockpitMetric.value(target)}", center, minOf(height - 5 * density, baseline + 21 * density), paint)
    }
}

/** Cut corners echo the selected cockpit preview without changing any child interactions. */
class CockpitPanelDrawable(private val fill: Int, private val edge: Int, private val density: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    override fun draw(canvas: Canvas) {
        val l = bounds.left + density; val t = bounds.top + density
        val r = bounds.right - density; val b = bounds.bottom - density
        val cut = minOf(18 * density, (r-l)/4, (b-t)/4)
        shape.reset(); shape.moveTo(l+cut,t); shape.lineTo(r-cut,t); shape.lineTo(r,t+cut)
        shape.lineTo(r,b-cut); shape.lineTo(r-cut,b); shape.lineTo(l+cut,b)
        shape.lineTo(l,b-cut); shape.lineTo(l,t+cut); shape.close()
        paint.style=Paint.Style.FILL; paint.color=fill; canvas.drawPath(shape,paint)
        paint.style=Paint.Style.STROKE; paint.strokeWidth=1.5f*density; paint.color=edge; canvas.drawPath(shape,paint)
    }
    override fun setAlpha(alpha: Int) { paint.alpha=alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { paint.colorFilter=colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Android") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
