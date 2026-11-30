package br.com.calculacorrida

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.View

object DriverPremium {
    fun surface(context:Context)=AppAppearance.palette(context).let { p ->
        GradientDrawable(GradientDrawable.Orientation.TL_BR,intArrayOf(p.input,p.panel)).apply {
            val density=context.resources.displayMetrics.density
            cornerRadius=24*density
            setStroke((density*.75f).toInt().coerceAtLeast(1),if(p.light)Color.rgb(216,218,225)else Color.rgb(61,65,75))
        }
    }
}

/** A drawn lens mark stays sharp at any tablet density without stock button glyphs. */
class SafetyLensView(context:Context):View(context) {
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas:Canvas) {
        super.onDraw(canvas)
        val p=AppAppearance.palette(context)
        val size=minOf(width,height).toFloat()
        canvas.save();canvas.translate((width-size)/2,(height-size)/2);canvas.scale(size/140,size/140)
        paint.style=Paint.Style.FILL;paint.shader=RadialGradient(70f,70f,68f,intArrayOf(Color.argb(46,239,190,65),Color.TRANSPARENT),null,Shader.TileMode.CLAMP)
        canvas.drawCircle(70f,70f,68f,paint);paint.shader=null
        paint.style=Paint.Style.STROKE;paint.strokeWidth=1f;paint.color=p.border;canvas.drawCircle(70f,70f,57f,paint)
        paint.strokeWidth=2.4f;paint.color=p.gold;canvas.drawRoundRect(RectF(33f,49f,107f,96f),11f,11f,paint)
        val top=Path().apply{moveTo(49f,49f);lineTo(55f,39f);lineTo(84f,39f);lineTo(91f,49f)};canvas.drawPath(top,paint)
        canvas.drawCircle(70f,72f,15f,paint);paint.strokeWidth=1.2f;canvas.drawCircle(70f,72f,9f,paint)
        paint.style=Paint.Style.FILL;canvas.drawCircle(96f,59f,2.2f,paint)
        canvas.restore()
    }
}
